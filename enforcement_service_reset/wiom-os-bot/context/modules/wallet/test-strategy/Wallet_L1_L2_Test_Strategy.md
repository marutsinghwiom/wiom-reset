# Wallet Module — L1+L2 Test Strategy v2.0

**Date:** 2026-03-26
**Author:** Mukul (QA + spec authority)
**Cross-reviewer:** Adit (SD2)
**SD sign-off:** Satyam
**Governed by:** Testing Operating Model v1.3, Module Test Strategy Template v1.0
**Services covered:** PS v1.4 (Payment Service) + CS v1.3 (Compensation Service)
**Track:** B Phase A (backend L1+L2 — before Devender codes)

---

## §0. Start Here

### A. What module truth must never be wrong?

> Wallet balance, available balance for withdrawal, settlement amounts, deposit pool balance, and compensation posture must always reflect the exact system state. A CSP must never see a withdrawable amount they can't actually withdraw, or a settled amount that doesn't match what was locked.

### B. What frontend behavior must never be invented locally?

> App must never compute available_balance (wallet_balance - reserved_for_settlement), never determine withdrawal eligibility from local state, never derive posture labels from raw trigger arrays, never compute earnings totals from individual credits.

### C. What user outcome must always be possible?

> A CSP must always be able to glance at their wallet and know: how much do I have, can I withdraw today, and what did I earn this cycle — within 2 seconds.

---

## §0.5 Coverage Map

Every testable surface in PS v1.4 and CS v1.3 mapped to its test IDs.

### PS v1.4 — 10 Consumed Events

| # | Handler | Section | Test IDs |
|---|---|---|---|
| 1 | SETTLEMENT_LOCKED | H-PS-01 | L1-WAL-001 – L1-WAL-009 |
| 2 | COMP_INTERVENTION_SUPPORT_CREATED | H-PS-02 | L1-WAL-010 – L1-WAL-018 |
| 3 | EXIT_TRIGGER_SETTLEMENT | H-PS-03 | L1-WAL-019 – L1-WAL-027 |
| 4 | DEVICE_WRITE_OFF_CONFIRMED | H-PS-04 | L1-WAL-028 – L1-WAL-036 |
| 5 | CUSTODY_CARRY_FEE_ACCRUED | H-PS-05 | L1-WAL-037 – L1-WAL-045 |
| 6 | CUSTODY_STATE_CHANGED | H-PS-06 | L1-WAL-046 – L1-WAL-054 |
| 7 | CUSTODY_CONDITION_CLASSIFIED | H-PS-07 | L1-WAL-055 – L1-WAL-063 |
| 8 | CUSTODY_CONFIRMED | H-PS-08 | L1-WAL-064 – L1-WAL-071 |
| 9 | COMP_POSTURE_CHANGED | H-PS-09 | L1-WAL-072 – L1-WAL-080 |
| 10 | SETTLEMENT_CORRECTION_ISSUED | H-PS-10 | L1-WAL-081 – L1-WAL-090 |

### PS v1.4 — 3 Commands

| # | Command | Section | Test IDs |
|---|---|---|---|
| 11 | WITHDRAW_REQUEST | H-PS-11 | L1-WAL-091 – L1-WAL-103 |
| 12 | REGISTER_BANK_ACCOUNT | H-PS-12 | L1-WAL-104 – L1-WAL-112 |
| 13 | CROSS_LEDGER_TRANSFER | H-PS-13 | L1-WAL-113 – L1-WAL-121 |

### PS v1.4 — 3 Read Endpoints

| # | Endpoint | Section | Test IDs |
|---|---|---|---|
| 14 | GET /payment/{csp_id}/wallet-summary | H-PS-14 | L1-WAL-122 – L1-WAL-128 |
| 15 | GET /payment/{csp_id}/earnings | H-PS-15 | L1-WAL-129 – L1-WAL-134 |
| 16 | GET /payment/{csp_id}/deposits | H-PS-16 | L1-WAL-135 – L1-WAL-140 |

### CS v1.3 — 16 Consumed Events

| # | Handler | Section | Test IDs |
|---|---|---|---|
| 17 | CL_CONNECTION_ACTIVATED | H-CS-01 | L1-WAL-141 – L1-WAL-149 |
| 18 | CL_DEACTIVATION_INITIATED | H-CS-02 | L1-WAL-150 – L1-WAL-157 |
| 19 | CL_CONNECTION_DEACTIVATED | H-CS-03 | L1-WAL-158 – L1-WAL-165 |
| 20 | CL_CSP_CHANGED | H-CS-04 | L1-WAL-166 – L1-WAL-174 |
| 21 | EVALUATION_CYCLE_CLOSED | H-CS-05 | L1-WAL-175 – L1-WAL-184 |
| 22 | ENFORCEMENT_POSTURE_UPDATED | H-CS-06 | L1-WAL-185 – L1-WAL-195 |
| 23 | ES_HEALTHY_CYCLE_CONFIRMED | H-CS-07 | L1-WAL-196 – L1-WAL-203 |
| 24 | CI_SUPPORT_DISBURSEMENT_APPROVED | H-CS-08 | L1-WAL-204 – L1-WAL-212 |
| 25 | CUSTODY_CARRY_FEE_ACCRUED (CS-side) | H-CS-09 | L1-WAL-213 – L1-WAL-221 |
| 26 | EXIT_TRIGGER_UPSIDE_PAUSE | H-CS-10 | L1-WAL-222 – L1-WAL-229 |
| 27 | EXIT_TRIGGER_SETTLEMENT (CS-side) | H-CS-11 | L1-WAL-230 – L1-WAL-239 |
| 28 | EXIT_INITIATED | H-CS-12 | L1-WAL-240 – L1-WAL-247 |
| 29 | EXIT_STAGE_CHANGED | H-CS-13 | L1-WAL-248 – L1-WAL-255 |
| 30 | EXIT_COMPLETED | H-CS-14 | L1-WAL-256 – L1-WAL-263 |
| 31 | CI_TERMINATED_BY_EXIT | H-CS-15 | L1-WAL-264 – L1-WAL-270 |
| 32 | SETTLEMENT_EXECUTION_COMPLETE | H-CS-16 | L1-WAL-271 – L1-WAL-278 |

### CS v1.3 — 3 Read Endpoints

| # | Endpoint | Section | Test IDs |
|---|---|---|---|
| 33 | GET /compensation/csp/{csp_id}/entitlement | H-CS-17 | L1-WAL-279 – L1-WAL-284 |
| 34 | GET /compensation/csp/{csp_id}/earnings | H-CS-18 | L1-WAL-285 – L1-WAL-291 |
| 35 | GET /compensation/csp/{csp_id}/settlement-status | H-CS-19 | L1-WAL-292 – L1-WAL-298 |

### Cross-Service + Adversarial

| Category | Section | Test IDs |
|---|---|---|
| Cross-service chain tests | §4.3 | L1-WAL-299 – L1-WAL-302 |
| Adversarial tests | §4.4 | L1-WAL-303 – L1-WAL-308 |

### Layer 2 Architecture Tests

| Category | Section | Test IDs |
|---|---|---|
| Architecture compliance | §5 | L2-WAL-001 – L2-WAL-013 |

**Total coverage:** 35 testable surfaces. 308 L1 tests + 13 L2 tests = 321 tests.

---

## §1. Test Objective

### 1.1 One-line objective

> Ensure the **Wallet module** (PS + CS) faithfully computes wallet balance, enforces withdrawal rules, processes settlements correctly, and reflects compensation posture — all verifiable against locked build specs.

### 1.2 What this L1+L2 test strategy must prove

- PS returns correct wallet state, balances, and deposit pool per §3.3 schema and §5 handler logic
- CS returns correct posture, bonus tier, and settlement state per §3.2 transitions and §5 handler logic
- Both services enforce idempotency, auth, guards, and transactional atomicity per their §5 handler tables
- Read endpoints (§6B) return exactly the fields specified — no extra, no missing
- Every §11 conformance test in both specs has a corresponding L1 test
- Wire format is snake_case throughout. DomainEvent envelope is complete on all emitted events.

---

## §2. Source Artifacts

| Artifact | Version | Status |
|---|---|---|
| PS Build Spec | v1.4 APPROVED | Locked |
| CS Build Spec | v1.3 APPROVED | Locked |
| Payment OS | v1.8 LOCKED | Locked |
| Compensation OS | v1.9 LOCKED | Locked |
| ESR | v2.19 LOCKED | Locked |
| Testing Operating Model | v1.3 | Active |

---

## §3. Truth Under Test

### 3.1 PS — Payment Service Truth

| Type | What |
|---|---|
| States | ACTIVE, HOLD, FROZEN, SETTLING, CLOSED (5 wallet states) |
| Actions | WITHDRAW_REQUEST, CROSS_LEDGER_TRANSFER, REGISTER_BANK_ACCOUNT |
| Consequences | Balance change, settlement reservation, deposit forfeiture, liability creation, withdrawal execution |
| Transitions | WT-1 through WT-9 (posture-driven + exit-driven) |
| Precedence | EXIT_TRIGGER_SETTLEMENT > Freeze/Hold > SETTLEMENT_LOCKED > Credits > WITHDRAW_REQUEST |
| Terminal | CLOSED — all balances resolved, ledger archived |

### 3.2 CS — Compensation Service Truth

| Type | What |
|---|---|
| States | FULL, BONUS_SUSPENDED, FINANCIAL_HOLD, PAYOUT_FROZEN, SETTLED (5 posture states) |
| Actions | None external (all event-driven) |
| Consequences | Posture change, bonus eligibility change, settlement lock, settlement correction |
| Transitions | T1 through T10 (enforcement-driven + exit-driven) |
| Precedence | PAYOUT_FROZEN > FINANCIAL_HOLD > BONUS_SUSPENDED > FULL (severity ordering) |
| Revert algorithm | resolvePostureFromActiveTriggers (FPV_FLAGGED > RESTRICTED > CAPABILITY_RESET > empty=FULL) |
| Terminal | SETTLED — ledger closed, irreversible |

### 3.3 Cross-service truth (PS <-> CS)

| Chain | How it works |
|---|---|
| CS posture -> PS wallet state | COMP_POSTURE_CHANGED drives WT-1 through WT-5 (FULL->ACTIVE, FINANCIAL_HOLD->HOLD, PAYOUT_FROZEN->FROZEN) |
| CS settlement -> PS credit | SETTLEMENT_LOCKED drives wallet credit + reservation |
| CS correction -> PS adjustment | SETTLEMENT_CORRECTION_ISSUED drives wallet credit (PAYABLE) or recovery (RECOVERY_REQUIRED) |
| PS settlement complete -> CS close | SETTLEMENT_EXECUTION_COMPLETE drives CS -> SETTLED |
| CS intervention -> PS credit | COMP_INTERVENTION_SUPPORT_CREATED drives wallet credit |

---

## §3.5 Testability Surfaces

These are infrastructure requirements that the test environment MUST provide for L1+L2 execution.

### Admin State Manipulation

| Surface | Purpose | Required Capability |
|---|---|---|
| Wallet state override | Set wallet to any of 5 states (ACTIVE/HOLD/FROZEN/SETTLING/CLOSED) | Admin API or direct DB seed |
| Posture state override | Set posture to any of 5 states (FULL/BONUS_SUSPENDED/FINANCIAL_HOLD/PAYOUT_FROZEN/SETTLED) | Admin API or direct DB seed |
| Balance injection | Set wallet_balance, reserved_for_settlement, liability_balance to exact values | Admin API or direct DB seed |
| Deposit pool injection | Set deposit ledger entries to exact values | Admin API or direct DB seed |
| Tranche gate manipulation | Set tranche_1_completed, tranche_2_gate_satisfied independently | Admin API or direct DB seed |
| processed_events clear | Reset idempotency state for re-testing | Admin API |

### Batch Trigger Controls

| Surface | Purpose | Required Capability |
|---|---|---|
| Withdrawal batch trigger | Trigger withdrawal batch processing on demand (not waiting for cron) | Admin API endpoint |
| P192 timeout simulation | Force-expire INITIATED withdrawal executions | Clock override or admin API |
| Settlement ordering trigger | Simulate settlement-day ordering constraints | Admin API |

### Clock Override

| Surface | Purpose | Required Capability |
|---|---|---|
| effectiveAt manipulation | Send posture events with controlled timestamps for stale guard testing | Test fixture with explicit timestamps |
| P175 day simulation | Override current day to test withdrawal window guards | System clock override or test param |
| Earning period boundaries | Set earning_period_start/end for cycle boundary testing | Admin API or direct DB seed |
| Locked cycle identification | Set cycle_id to match or not match locked cycles | Test fixture |

### Event Capture

| Surface | Purpose | Required Capability |
|---|---|---|
| Emitted event log | Capture all events emitted by PS and CS during test | In-memory event bus with capture |
| Event ordering verification | Verify emission order across multiple events | Ordered event capture with timestamps |
| INTERNAL event isolation | Verify INTERNAL events are NOT in external dispatch | Separate capture for internal vs external |

---

## §4. Layer 1 — Truth Conformance Tests

### 4.1 PS Handler Truth Tests

Each test traces to a PS v1.4 §11 test ID.

#### H-PS-01: SETTLEMENT_LOCKED (from compensation-svc)

Wallet credit + reservation + liability auto-adjust.

**§11 cross-ref:** T-08, T-09, T-23, E-03, E-12, E-13, ADV-PS-01, ADV-PS-03

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-001 | Settlement credits wallet correctly | PS §5 SETTLEMENT_LOCKED action (1)-(5) | ACTIVE wallet, balance=5000, locked_amount=3000 | wallet_balance=8000, reserved_for_settlement=3000, settlement_records row LOCKED | Must NOT credit without creating settlement_records row. Must NOT leave reserved_for_settlement at 0 after lock. |
| L1-WAL-002 | Liability auto-adjustment on settlement (T-09) | PS §5 SETTLEMENT_LOCKED action (4), INV-PAY-02 | ACTIVE, balance=5000, liability_balance=2000, locked_amount=5000 | wallet_balance=8000 after credit, then auto-adjust: liability reduced by min(liability, wallet_balance). LIABILITY_AUTO_ADJUSTED emitted as INTERNAL. | Must NOT skip auto-adjustment when liability > 0. Must NOT route LIABILITY_AUTO_ADJUSTED externally (E-13). |
| L1-WAL-003 | Reservation atomicity (INV-PS-12, T-08) | PS §5 SETTLEMENT_LOCKED, INV-PS-12 | ACTIVE | reserved_for_settlement set in SAME transaction as credit | Must NOT have intermediate commit between credit and reservation. |
| L1-WAL-004 | Duplicate cycleId — no-op | PS §5 guard, ID-CS-04 | After L1-WAL-001 | Same cycleId -> 200, no state change | Must NOT create duplicate settlement_records row. |
| L1-WAL-005 | CLOSED wallet — idempotent no-op | PS §5 guard | CLOSED | Valid SETTLEMENT_LOCKED | 200 no-op | Must NOT credit a CLOSED wallet. |
| L1-WAL-006 | CSP not found | PS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create wallet for unknown CSP. |
| L1-WAL-007 | Wrong source service | PS §5 auth | X-Source-Service: exit-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-008 | Missing auth header | PS §5 auth | No X-Source-Service header | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process without source identification. |
| L1-WAL-009 | Idempotency — duplicate event_id | PS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-credit. |

#### H-PS-02: COMP_INTERVENTION_SUPPORT_CREATED (from compensation-svc)

Wallet credit + liability auto-adjust. TRUTH-DERIVED. Guard: CLOSED = no-op.

**§11 cross-ref:** T-10, T-11, E-04, E-13, INV-PAY-02

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-010 | Intervention credits wallet correctly | PS §5 COMP_INTERVENTION_SUPPORT_CREATED | ACTIVE wallet, balance=5000, intervention_amount=2000 | wallet_balance=7000, ledger entry INTERVENTION_CREDIT | Must NOT credit without ledger entry. |
| L1-WAL-011 | Liability auto-adjust on intervention credit | PS §5 action, INV-PAY-02 | ACTIVE, balance=3000, liability_balance=4000, intervention_amount=2000 | wallet_balance=5000, liability reduced by min(4000, 5000)=4000, liability_balance=0. LIABILITY_AUTO_ADJUSTED emitted INTERNAL. | Must NOT skip auto-adjustment when liability > 0. Must NOT route LIABILITY_AUTO_ADJUSTED externally. |
| L1-WAL-012 | CLOSED wallet — no-op | PS §5 CLOSED guard | CLOSED | Valid intervention event | 200 no-op, LOG_CLOSED_WALLET_CREDIT_SKIPPED | Must NOT credit a CLOSED wallet. |
| L1-WAL-013 | SETTLING wallet — credit applied | PS §5 | SETTLING wallet, intervention_amount=1000 | wallet_balance increased. Credit still applies during SETTLING. | Must NOT reject intervention during SETTLING. |
| L1-WAL-014 | TRUTH-DERIVED: PS trusts CS amount | PS §5 TRUTH-DERIVED class | Any ACTIVE state | PS applies amount exactly as received from CS. No local validation of intervention eligibility. | Must NOT re-validate intervention cap. Must NOT reject based on local rules. |
| L1-WAL-015 | CSP not found | PS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create wallet for unknown CSP. |
| L1-WAL-016 | Wrong source service | PS §5 auth | X-Source-Service: custody-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-017 | Missing auth header | PS §5 auth | No X-Source-Service header | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process without source identification. |
| L1-WAL-018 | Idempotency — duplicate event_id | PS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-credit. |

#### H-PS-03: EXIT_TRIGGER_SETTLEMENT (from exit-svc)

TRANCHE_1 (->SETTLING) + TRANCHE_2 (->CLOSED). COMMAND class. Custody gate (PS-B10). Terminal-only SETTLEMENT_EXECUTION_COMPLETE emission.

**§11 cross-ref:** T-05, T-06, T-07, T-33, T-34, T-36, T-44, T-45, T-46, ADV-PS-02

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-019 | TRANCHE_1 -> SETTLING (T-05) | PS §5 EXIT_TRIGGER_SETTLEMENT TRANCHE_1 | ACTIVE wallet | wallet_state=SETTLING, tranche_1_completed=true, exit_reference_id set | Must NOT emit SETTLEMENT_EXECUTION_COMPLETE at TRANCHE_1 alone (T-44). |
| L1-WAL-020 | TRANCHE_2 -> CLOSED (T-06) | PS §5 EXIT_TRIGGER_SETTLEMENT TRANCHE_2 | SETTLING, tranche_1=true, tranche_2_gate=true | wallet_state=CLOSED, DEPOSIT_BALANCE_UPDATED(SETTLEMENT_RELEASE) + exactly 1 SETTLEMENT_EXECUTION_COMPLETE emitted | Must NOT transition to CLOSED without tranche_2_gate_satisfied=true (T-36). |
| L1-WAL-021 | TRANCHE_2 without gate — rejected (T-36, PS-B10) | PS §5 guard | SETTLING, tranche_1=true, tranche_2_gate=false | 422, LOG_TRANCHE2_CUSTODY_GATE_NOT_SATISFIED | Must NOT execute deposit settlement without custody gate. |
| L1-WAL-022 | TRANCHE_2 before TRANCHE_1 — rejected (ADV-PS-02) | PS §5 guard | ACTIVE (not SETTLING) | 422, LOG_TRANCHE_ORDER_VIOLATION | Must NOT process TRANCHE_2 when tranche_1_completed=false. |
| L1-WAL-023 | Forced S6 closure (T-07, T-34) | PS §5 P36 forced | SETTLING, incomplete settlement | CLOSED, post_exit_recoverable_due set, SETTLEMENT_EXECUTION_COMPLETE with exitFinancialStatus=RESIDUAL_DUE | Must NOT block S6 on incomplete accounting (INV-PS-15). |
| L1-WAL-024 | Exactly one SETTLEMENT_EXECUTION_COMPLETE on natural close (T-33, T-45) | PS §5 terminal-only rule | Both tranches complete | Exactly 1 event with exitFinancialStatus=CLEAN | Must NOT emit at TRANCHE_1. Must NOT emit twice. |
| L1-WAL-025 | CLOSED wallet — no-op (T-46) | PS §5 guard | CLOSED | EXIT_TRIGGER_SETTLEMENT arrives | 200 no-op | Must NOT re-process exit on already-CLOSED wallet. |
| L1-WAL-026 | Wrong source service | PS §5 auth | X-Source-Service: compensation-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-027 | Idempotency — duplicate event_id | PS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT re-execute tranche. |

#### H-PS-04: DEVICE_WRITE_OFF_CONFIRMED (from custody-svc)

Deposit forfeiture + residual->liability + custody gate (PS-B3). TRUTH-DERIVED.

**§11 cross-ref:** T-12, T-13, PS-B3, INV-PS-08

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-028 | Write-off forfeits deposit correctly | PS §5 DEVICE_WRITE_OFF_CONFIRMED | ACTIVE, deposit_ledger has DEPOSIT entry for netbox_id, deposit_amount=3000 | Deposit entry marked FORFEITED. DEPOSIT_BALANCE_UPDATED(WRITE_OFF) emitted. | Must NOT leave deposit entry in original state. |
| L1-WAL-029 | Residual transferred to liability | PS §5, INV-PS-08 | ACTIVE, deposit=3000, write_off_value=2000 | residual (3000-2000)=1000 added to liability_balance. Liability ledger entry created. | Must NOT silently drop residual. Must NOT add full deposit to liability. |
| L1-WAL-030 | Custody gate PS-B3 satisfied | PS §5 PS-B3 | SETTLING, awaiting custody gate | tranche_2_gate input updated. If all custody gates satisfied, tranche_2_gate_satisfied=true. | Must NOT set gate without all custody conditions met. |
| L1-WAL-031 | TRUTH-DERIVED: PS trusts custody-svc amount | PS §5 TRUTH-DERIVED | Any state | PS applies write_off_value exactly as received. No local device valuation. | Must NOT re-compute write-off amount locally. |
| L1-WAL-032 | CLOSED wallet — no-op | PS §5 guard | CLOSED | 200 no-op | Must NOT process write-off on CLOSED wallet. |
| L1-WAL-033 | SETTLING wallet — still processes | PS §5 | SETTLING | Write-off applies, deposit forfeited, custody gate updated | Must NOT reject write-off during SETTLING. |
| L1-WAL-034 | CSP not found | PS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-035 | Wrong source service | PS §5 auth | X-Source-Service: compensation-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-036 | Idempotency — duplicate event_id | PS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-forfeit. |

#### H-PS-05: CUSTODY_CARRY_FEE_ACCRUED (from custody-svc)

Wallet debit (total_accrual_units x RC-03). Locked cycle guard (PS-B7). TRUTH-DERIVED.

**§11 cross-ref:** T-14, PS-B7, ADV-PS-03, INV-PS-09

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-037 | Carry fee debits wallet correctly | PS §5 CUSTODY_CARRY_FEE_ACCRUED | ACTIVE, balance=10000, total_accrual_units=5, RC-03=200 | wallet_balance=9000. Ledger entry CARRY_FEE_DEBIT. | Must NOT debit without ledger entry. |
| L1-WAL-038 | Locked cycle guard (PS-B7) — carry fee for locked cycle rejected | PS §5 PS-B7 | Cycle already locked (SETTLEMENT_LOCKED processed for this cycle) | 200, carry fee forwarded to next cycle, locked settlement unchanged. LOG_CARRY_FEE_LOCKED_CYCLE_FORWARD. | Must NOT mutate locked settlement line items (ADV-PS-03). |
| L1-WAL-039 | Insufficient balance — partial debit or liability creation | PS §5, INV-PS-09 | ACTIVE, balance=500, carry_fee=1000 | Debit what's available OR create liability for shortfall. Behavior per spec. | Must NOT go below zero (INV-PAY-02). Must NOT silently skip the fee. |
| L1-WAL-040 | TRUTH-DERIVED: PS trusts custody-svc accrual | PS §5 TRUTH-DERIVED | Any ACTIVE state | PS applies total_accrual_units exactly as received. No local re-computation. | Must NOT re-derive accrual from device data. |
| L1-WAL-041 | CLOSED wallet — no-op | PS §5 guard | CLOSED | 200 no-op | Must NOT debit a CLOSED wallet for carry fees. |
| L1-WAL-042 | SETTLING wallet — still processes | PS §5 | SETTLING, not locked for this cycle | Carry fee applied normally | Must NOT reject carry fees during SETTLING unless cycle locked. |
| L1-WAL-043 | CSP not found | PS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-044 | Wrong source service | PS §5 auth | X-Source-Service: exit-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-045 | Idempotency — duplicate event_id | PS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-debit. |

#### H-PS-06: CUSTODY_STATE_CHANGED (from custody-svc)

ONLY processes RETURNED+HANDOVER_CONFIRMED (DEVICE_RETURN_CREDIT). All other pairs = no-op. Locked cycle guard.

**§11 cross-ref:** T-15, T-16, INV-PS-10

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-046 | RETURNED + HANDOVER_CONFIRMED -> DEVICE_RETURN_CREDIT | PS §5 CUSTODY_STATE_CHANGED | ACTIVE, custody_state=RETURNED, custody_sub_state=HANDOVER_CONFIRMED | Deposit ledger: DEVICE_RETURN_CREDIT entry. DEPOSIT_BALANCE_UPDATED emitted. | Must NOT skip credit on valid return. |
| L1-WAL-047 | Non-matching pair -> no-op (e.g., ISSUED + DISPATCHED) | PS §5 filter rule | ACTIVE, custody_state=ISSUED, custody_sub_state=DISPATCHED | 200 no-op. No ledger change. | Must NOT process non-RETURNED+HANDOVER_CONFIRMED pairs. |
| L1-WAL-048 | RETURNED + non-HANDOVER_CONFIRMED -> no-op | PS §5 filter rule | ACTIVE, custody_state=RETURNED, custody_sub_state=PENDING_INSPECTION | 200 no-op | Must NOT credit deposit before handover confirmed. |
| L1-WAL-049 | Locked cycle guard | PS §5 locked cycle | Cycle already locked for this CSP | Credit applied to next cycle or deferred per spec. | Must NOT mutate locked settlement entries. |
| L1-WAL-050 | CLOSED wallet — no-op | PS §5 guard | CLOSED | 200 no-op | Must NOT process custody state on CLOSED wallet. |
| L1-WAL-051 | SETTLING wallet — credit still applies | PS §5 | SETTLING | DEVICE_RETURN_CREDIT applied if cycle not locked | Must NOT reject valid return credit during SETTLING. |
| L1-WAL-052 | CSP not found | PS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-053 | Wrong source service | PS §5 auth | X-Source-Service: exit-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-054 | Idempotency — duplicate event_id | PS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-credit deposit. |

#### H-PS-07: CUSTODY_CONDITION_CLASSIFIED (from custody-svc)

DAMAGED->DAMAGE_CLAIM (RC-05). LOST->LOSS_RECOVERY (RC-06). FUNCTIONAL->no-op. Locked cycle guard.

**§11 cross-ref:** T-17, T-18, T-19, INV-PS-11

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-055 | DAMAGED -> DAMAGE_CLAIM at RC-05 rate | PS §5 CUSTODY_CONDITION_CLASSIFIED | ACTIVE, condition=DAMAGED, RC-05 rate known | liability_balance increased by RC-05 amount. Ledger entry DAMAGE_CLAIM. | Must NOT apply wrong rate card. Must NOT skip liability entry. |
| L1-WAL-056 | LOST -> LOSS_RECOVERY at RC-06 rate | PS §5 CUSTODY_CONDITION_CLASSIFIED | ACTIVE, condition=LOST, RC-06 rate known | liability_balance increased by RC-06 amount. Ledger entry LOSS_RECOVERY. | Must NOT apply wrong rate card for lost device. |
| L1-WAL-057 | FUNCTIONAL -> no-op | PS §5 filter rule | ACTIVE, condition=FUNCTIONAL | 200 no-op. No liability change. | Must NOT create liability for functional device. |
| L1-WAL-058 | Locked cycle guard | PS §5 locked cycle | Cycle already locked | Claim applied to next cycle or deferred per spec. | Must NOT mutate locked settlement entries. |
| L1-WAL-059 | CLOSED wallet — no-op | PS §5 guard | CLOSED | 200 no-op | Must NOT process condition classification on CLOSED wallet. |
| L1-WAL-060 | SETTLING wallet — still processes | PS §5 | SETTLING | Liability claim applied | Must NOT reject claims during SETTLING. |
| L1-WAL-061 | CSP not found | PS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-062 | Wrong source service | PS §5 auth | X-Source-Service: exit-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-063 | Idempotency — duplicate event_id | PS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-charge liability. |

#### H-PS-08: CUSTODY_CONFIRMED (from custody-svc)

If SETTLING+tranche_1_done: sets tranche_2_gate_satisfied. If not SETTLING: records for future reference.

**§11 cross-ref:** T-20, T-21, PS-B10

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-064 | SETTLING + tranche_1_done -> tranche_2_gate_satisfied | PS §5 CUSTODY_CONFIRMED | SETTLING, tranche_1_completed=true | tranche_2_gate_satisfied=true. Ready for TRANCHE_2. | Must NOT set gate before tranche_1 complete. |
| L1-WAL-065 | Not SETTLING -> records for future reference | PS §5 CUSTODY_CONFIRMED | ACTIVE | Custody confirmation recorded. No tranche gate change. | Must NOT set tranche_2_gate on non-SETTLING wallet. |
| L1-WAL-066 | SETTLING + tranche_1 NOT done -> records only | PS §5 CUSTODY_CONFIRMED | SETTLING, tranche_1_completed=false | Custody confirmation recorded. tranche_2_gate_satisfied=false. | Must NOT prematurely set gate. |
| L1-WAL-067 | CLOSED wallet — no-op | PS §5 guard | CLOSED | 200 no-op | Must NOT modify CLOSED wallet. |
| L1-WAL-068 | CSP not found | PS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-069 | Wrong source service | PS §5 auth | X-Source-Service: exit-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-070 | Missing auth header | PS §5 auth | No X-Source-Service header | 403 | Must NOT process without source identification. |
| L1-WAL-071 | Idempotency — duplicate event_id | PS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-set gate. |

#### H-PS-09: COMP_POSTURE_CHANGED (from compensation-svc)

Authoritative overwrite (PS-B1). Posture->wallet state mapping. Stale effectiveAt guard. SETTLING/CLOSED immune.

**§11 cross-ref:** T-24 through T-35, SM-CS-01 through SM-CS-07

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-072 | FULL -> ACTIVE (T-25, T-28) | PS §5 posture mapping | HOLD wallet, newPosture=FULL | wallet_state=ACTIVE | Must NOT leave wallet in HOLD when posture is FULL. |
| L1-WAL-073 | FINANCIAL_HOLD -> HOLD (T-24) | PS §5 posture mapping | ACTIVE wallet, newPosture=FINANCIAL_HOLD | wallet_state=HOLD, withdrawals blocked | Must NOT allow withdrawal in HOLD state. |
| L1-WAL-074 | PAYOUT_FROZEN -> FROZEN (T-26, T-27) | PS §5 posture mapping | ACTIVE or HOLD, newPosture=PAYOUT_FROZEN | wallet_state=FROZEN | Must NOT allow withdrawal in FROZEN state. |
| L1-WAL-075 | BONUS_SUSPENDED -> no wallet change (T-32) | PS §5 posture mapping | ACTIVE, newPosture=BONUS_SUSPENDED | wallet_state=ACTIVE (unchanged), posture_state=BONUS_SUSPENDED | Must NOT change wallet_state for BONUS_SUSPENDED. |
| L1-WAL-076 | Stale effectiveAt rejected (T-31, T-35) | PS §5 stale guard | Last effectiveAt=T2, incoming effectiveAt=T1 (T1 < T2) | 200 no-op, LOG_STALE_POSTURE_DISCARDED | Must NOT apply older posture over newer. |
| L1-WAL-077 | SETTLING — posture ignored (T-29) | PS §5 guard | SETTLING | 200 no-op, LOG_POSTURE_CHANGE_AFTER_EXIT_DISCARDED | Must NOT change wallet_state after exit triggered. |
| L1-WAL-078 | CLOSED — posture ignored (T-30) | PS §5 guard | CLOSED | 200 no-op, LOG_POSTURE_CHANGE_AFTER_EXIT_DISCARDED | Must NOT change wallet_state after exit completed. |
| L1-WAL-079 | Authoritative overwrite (PS-B1) — no local re-derivation | PS §5 PS-B1 | Any non-terminal state | PS applies newPosture exactly. Does NOT resolve from triggers. | Must NOT re-derive posture locally. CS is authority. |
| L1-WAL-080 | Idempotency — duplicate event_id | PS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT re-apply posture. |

#### H-PS-10: SETTLEMENT_CORRECTION_ISSUED (from compensation-svc)

PAYABLE (credit) or RECOVERY_REQUIRED (debit or defer). CLOSED wallet corrections allowed.

**§11 cross-ref:** T-47 through T-53, SC-CS-01 through SC-CS-08

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-081 | PAYABLE correction credits wallet (T-47) | PS §5 SETTLEMENT_CORRECTION action (1) | ACTIVE, existing SETTLED record | wallet_balance increased, immutable ledger entry created | Must NOT modify original settlement_records row. |
| L1-WAL-082 | RECOVERY_REQUIRED — sufficient balance (T-50) | PS §5 action (2) | ACTIVE, balance >= abs(correction_amount) | wallet_balance debited, resolution=RECOVERABLE | Must NOT go negative (INV-PAY-02). |
| L1-WAL-083 | RECOVERY_REQUIRED — insufficient -> deferred (T-51) | PS §5 action (2) | ACTIVE, balance < abs(correction_amount) | Wallet NOT debited, recovery_queue entry created, LOG_PS_RECOVERY_DEFERRED | Must NOT debit wallet below zero. Must NOT silently drop recovery. |
| L1-WAL-084 | Non-existent settlement ref (T-49) | PS §5 guard | original_settlement_ref not found | 422, LOG_PS_CORRECTION_REF_NOT_FOUND | Must NOT create correction for non-existent settlement. |
| L1-WAL-085 | CLOSED wallet PAYABLE accepted (T-52) | PS §5 CLOSED correction rule | CLOSED, correction_intent=PAYABLE | Wallet credited, wallet_state remains CLOSED | Must NOT reopen CLOSED wallet. Must NOT transition away from CLOSED. |
| L1-WAL-086 | CLOSED wallet RECOVERY_REQUIRED deferred (T-53) | PS §5 CLOSED correction rule | CLOSED, correction_intent=RECOVERY_REQUIRED | Recovery deferred, wallet not debited, state stays CLOSED | Must NOT debit CLOSED wallet. |
| L1-WAL-087 | Multiple corrections cumulative | PS §5, SC-CS-06 | Two corrections for same settlement | Both applied independently, running total correct | Must NOT overwrite first correction with second. |
| L1-WAL-088 | CSP not found | PS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-089 | Wrong source service | PS §5 auth | X-Source-Service: custody-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-090 | Idempotency — duplicate event_id | PS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-correct. |

#### H-PS-11: WITHDRAW_REQUEST (POST /payment/withdraw)

CSP App. Two-entity model (request->batch->execution). P175 day guard, P176 cap, available balance, settlement ordering.

**§11 cross-ref:** T-14 through T-22, T-38 through T-43

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-091 | Request creates request only — no execution (T-38) | PS §6 two-entity model | ACTIVE, withdrawal day, balance sufficient | withdrawal_requests REQUESTED, NO withdrawal_executions, wallet_balance unchanged | Must NOT debit wallet at request time. Must NOT emit WITHDRAWAL_INITIATED at request time. |
| L1-WAL-092 | Non-withdrawal day rejected (T-15) | PS §6 P175 guard, INV-PS-16 | ACTIVE, today NOT in P175 | 422, LOG_WITHDRAWAL_WINDOW_CLOSED, next_withdrawal_day in response | Must NOT process withdrawal outside P175 days. |
| L1-WAL-093 | HOLD blocks withdrawal (T-16) | PS §6 INV-PAY-03 | HOLD wallet | 422, LOG_WITHDRAWAL_BLOCKED_BY_FREEZE | Must NOT allow withdrawal in HOLD. |
| L1-WAL-094 | FROZEN blocks withdrawal (T-17) | PS §6 INV-PAY-03 | FROZEN wallet | 422, LOG_WITHDRAWAL_BLOCKED_BY_FREEZE | Must NOT allow withdrawal in FROZEN. |
| L1-WAL-095 | SETTLING blocks withdrawal | PS §6 | SETTLING wallet | 422, LOG_WITHDRAWAL_BLOCKED_EXIT_IN_PROGRESS | Must NOT allow withdrawal during settlement. |
| L1-WAL-096 | CLOSED blocks withdrawal | PS §6 | CLOSED wallet | 422, LOG_WITHDRAWAL_BLOCKED_WALLET_CLOSED | Must NOT allow withdrawal on CLOSED wallet. |
| L1-WAL-097 | Daily limit exceeded (T-19) | PS §6 P176 guard | withdrawal_count_today >= P176 | 422, LOG_WITHDRAWAL_DAILY_LIMIT_REACHED, remaining_count=0 | Must NOT allow more than P176 withdrawals per day. |
| L1-WAL-098 | Amount exceeds available balance (T-18) | PS §6 guard | amount > (wallet_balance - reserved_for_settlement) | 422, LOG_INSUFFICIENT_AVAILABLE_BALANCE | Must NOT allow withdrawal that would breach available balance. |
| L1-WAL-099 | Settlement ordering — delayed not rejected (T-21) | PS §6 FM-PAY-08 | Settlement day, SETTLEMENT_LOCKED not yet processed | 422, LOG_WITHDRAWAL_DELAYED_BY_SETTLEMENT, does NOT consume daily count | Must NOT consume daily count for delayed withdrawal. |
| L1-WAL-100 | Batch creates execution — wallet debited at INITIATED (T-39) | PS §6 two-entity model | REQUESTED withdrawal, batch triggered | withdrawal_executions INITIATED, wallet debited, WITHDRAWAL_INITIATED emitted atomically (INV-PS-18) | Must NOT create execution without debiting wallet. Must NOT emit event without execution. |
| L1-WAL-101 | P192 timeout -> FAILED (T-41) | PS §6 INV-PS-19 | Execution INITIATED past P192 threshold | execution_status=FAILED, wallet_balance restored, WITHDRAWAL_FAILED with reason=TIMEOUT | Must NOT leave execution INITIATED indefinitely. |
| L1-WAL-102 | Idempotency token dedup (T-42) | PS §7 | Same idempotency_token twice | 200 + same withdrawal_request_id | Must NOT create duplicate request. |
| L1-WAL-103 | CSP not found | PS §6 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create withdrawal for unknown CSP. |

#### H-PS-12: REGISTER_BANK_ACCOUNT (POST /payment/{csp_id}/register-bank-account)

From onboarding-svc. Creates csp_bank_accounts. Primary demotion. Masking.

**§11 cross-ref:** T-01, T-02, T-03, T-04

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-104 | First bank account registered as primary | PS §6 REGISTER_BANK_ACCOUNT | ACTIVE, no existing bank accounts | csp_bank_accounts row created, is_primary=true, account_number masked | Must NOT leave first account as non-primary. |
| L1-WAL-105 | Second account demotes previous primary | PS §6 primary demotion | ACTIVE, one existing primary | New account becomes primary, old account is_primary=false | Must NOT have two primary accounts. |
| L1-WAL-106 | Account number masking (T-03) | PS §6 masking rule | Valid account_number | Stored: full. Returned in reads: masked (last 4 digits visible). | Must NOT return unmasked account number in any read endpoint. |
| L1-WAL-107 | Duplicate account number rejected (T-04) | PS §6 guard | Account number already registered for this CSP | 422, LOG_DUPLICATE_BANK_ACCOUNT | Must NOT create duplicate bank account entry. |
| L1-WAL-108 | CLOSED wallet — rejected | PS §6 guard | CLOSED | 422, LOG_BANK_REGISTRATION_CLOSED_WALLET | Must NOT register bank account on CLOSED wallet. |
| L1-WAL-109 | SETTLING wallet — rejected | PS §6 guard | SETTLING | 422, LOG_BANK_REGISTRATION_DURING_EXIT | Must NOT register bank account during exit. |
| L1-WAL-110 | CSP not found | PS §6 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create bank account for unknown CSP. |
| L1-WAL-111 | Wrong source service | PS §6 auth | X-Source-Service: exit-svc (not onboarding-svc) | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-112 | Idempotency — duplicate request | PS §7 | Same registration payload twice | 200, same bank_account_id | Must NOT create duplicate account. |

#### H-PS-13: CROSS_LEDGER_TRANSFER (POST /payment/cross-ledger-transfer)

CSP App. Wallet->deposit. ACTIVE-only (INV-PS-20). Atomic. SECURITY_FROM_WALLET entry.

**§11 cross-ref:** T-55, T-56, T-57, INV-PS-20

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-113 | Successful transfer: wallet debited, deposit credited atomically | PS §6 CROSS_LEDGER_TRANSFER | ACTIVE, wallet_balance=10000, transfer_amount=3000 | wallet_balance=7000, deposit_ledger: SECURITY_FROM_WALLET entry +3000. Both in same tx. | Must NOT have partial commit (wallet debited but deposit not credited). |
| L1-WAL-114 | ACTIVE-only guard (INV-PS-20) — HOLD rejected | PS §6 INV-PS-20 | HOLD wallet | 422, LOG_CROSS_LEDGER_BLOCKED_BY_STATE | Must NOT allow transfer from non-ACTIVE wallet. |
| L1-WAL-115 | ACTIVE-only guard — FROZEN rejected | PS §6 INV-PS-20 | FROZEN wallet | 422, LOG_CROSS_LEDGER_BLOCKED_BY_STATE | Must NOT allow transfer from FROZEN wallet. |
| L1-WAL-116 | ACTIVE-only guard — SETTLING rejected | PS §6 INV-PS-20 | SETTLING wallet | 422, LOG_CROSS_LEDGER_BLOCKED_BY_STATE | Must NOT allow transfer during exit. |
| L1-WAL-117 | ACTIVE-only guard — CLOSED rejected | PS §6 INV-PS-20 | CLOSED wallet | 422, LOG_CROSS_LEDGER_BLOCKED_BY_STATE | Must NOT allow transfer from CLOSED wallet. |
| L1-WAL-118 | Insufficient wallet balance | PS §6 guard | ACTIVE, wallet_balance=1000, transfer_amount=5000 | 422, LOG_INSUFFICIENT_WALLET_BALANCE | Must NOT debit wallet below zero. |
| L1-WAL-119 | CSP not found | PS §6 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create transfer for unknown CSP. |
| L1-WAL-120 | Idempotency — duplicate request | PS §7 | Same idempotency_token twice | 200, same transfer_id | Must NOT double-transfer. |
| L1-WAL-121 | DEPOSIT_BALANCE_UPDATED emitted | PS §6 emission | Successful transfer | DEPOSIT_BALANCE_UPDATED(SECURITY_FROM_WALLET) emitted | Must NOT skip event emission on successful transfer. |

#### H-PS-14: GET /payment/{csp_id}/wallet-summary

Fields: wallet_state, wallet_balance, available_balance, reserved_for_settlement, liability_balance, deposit_summary, posture_state, last_withdrawal_date, withdrawal_count_today.

**§11 cross-ref:** §6B field conformance

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-122 | Returns exact §6B fields — all present | PS §6B | ACTIVE CSP with data | wallet_state, wallet_balance, available_balance, reserved_for_settlement, liability_balance, deposit_summary (current_ledger_balance, devices_issued, devices_returned, devices_pending), posture_state, last_withdrawal_date, withdrawal_count_today | Must NOT return fields not in §6B. Must NOT omit any §6B field. |
| L1-WAL-123 | available_balance computed correctly | PS §6B | balance=10000, reserved=3000 | available_balance=7000 | Must NOT return raw wallet_balance as available. Must NOT compute on frontend. |
| L1-WAL-124 | Zero balance CSP | PS §6B | New CSP, no transactions | wallet_balance=0, available_balance=0, reserved_for_settlement=0, liability_balance=0 | Must NOT return null for numeric fields. |
| L1-WAL-125 | Response envelope present | PS §6B | Any state | data + metadata (data_freshness, last_updated_at, service="payment-svc", version="v1") | Must NOT omit metadata block. |
| L1-WAL-126 | Entity not found | PS §6B | Non-existent csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT return 200 with empty data for non-existent CSP. |
| L1-WAL-127 | Entity ownership — cross-CSP blocked | PS §6B | CSP A reads CSP B's wallet | 403 | Must NOT allow cross-CSP reads. |
| L1-WAL-128 | No state mutation on GET | PS §6B | Any state | State unchanged, no events emitted, no audit rows | Must NOT mutate on GET. |

#### H-PS-15: GET /payment/{csp_id}/earnings

Fields: settlement_records array, paginated.

**§11 cross-ref:** §6B field conformance

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-129 | Returns exact §6B fields per settlement record | PS §6B | CSP with settlement history | Array of: settlement_id, cycle_id, locked_amount, entitlement_breakdown, settlement_status, locked_at, executed_at. Paginated. | Must NOT include internal fields beyond §6B. |
| L1-WAL-130 | Pagination works correctly | PS §6B | CSP with >1 page of settlements | First page returns page_size items + next cursor. Second page returns remaining. | Must NOT return all records when paginated. |
| L1-WAL-131 | Empty earnings — new CSP | PS §6B | New CSP, no settlements | Empty array, 200 | Must NOT return 404 for CSP with no earnings. |
| L1-WAL-132 | Entity not found | PS §6B | Non-existent csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT return 200 with empty data for non-existent CSP. |
| L1-WAL-133 | Entity ownership — cross-CSP blocked | PS §6B | CSP A reads CSP B's earnings | 403 | Must NOT allow cross-CSP reads. |
| L1-WAL-134 | No state mutation on GET | PS §6B | Any state | State unchanged, no events emitted | Must NOT mutate on GET. |

#### H-PS-16: GET /payment/{csp_id}/deposits

Fields: deposit_ledger entries, paginated.

**§11 cross-ref:** §6B field conformance

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-135 | Returns exact §6B fields per deposit entry | PS §6B | CSP with deposit entries | Array of: ledger_entry_id, entry_type, amount, netbox_id, current_ledger_balance, cash_status, entry_sequence, created_at. Paginated. | Must NOT include internal fields beyond §6B. |
| L1-WAL-136 | Pagination works correctly | PS §6B | CSP with >1 page of deposits | First page returns page_size items + next cursor. Second page returns remaining. | Must NOT return all records when paginated. |
| L1-WAL-137 | Empty deposits — new CSP | PS §6B | New CSP, no deposit entries | Empty array, 200 | Must NOT return 404 for CSP with no deposits. |
| L1-WAL-138 | Entity not found | PS §6B | Non-existent csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT return 200 with empty data for non-existent CSP. |
| L1-WAL-139 | Entity ownership — cross-CSP blocked | PS §6B | CSP A reads CSP B's deposits | 403 | Must NOT allow cross-CSP reads. |
| L1-WAL-140 | No state mutation on GET | PS §6B | Any state | State unchanged, no events emitted | Must NOT mutate on GET. |

---

### 4.2 CS Handler Truth Tests

Each test traces to a CS v1.3 §11 test ID.

#### H-CS-01: CL_CONNECTION_ACTIVATED (from cl-svc)

Stock increment, first-month rule, RESUME vs INITIAL.

**§11 cross-ref:** CC-CS-01, CC-CS-02, CC-CS-03

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-141 | INITIAL activation increments stock | CS §5 CL_CONNECTION_ACTIVATED | FULL posture, activation_type=INITIAL | active_connection_stock incremented by 1. COMP_CONNECTION_CREDIT_ISSUED emitted. | Must NOT skip stock increment. Must NOT skip credit emission. |
| L1-WAL-142 | RESUME activation increments stock | CS §5 CL_CONNECTION_ACTIVATED | FULL posture, activation_type=RESUME | active_connection_stock incremented by 1. COMP_CONNECTION_CREDIT_ISSUED emitted. | Must NOT treat RESUME differently from INITIAL for stock count. |
| L1-WAL-143 | First-month rule — pro-rata credit | CS §5 first-month rule | FULL, activation mid-cycle (day 15 of 30-day cycle) | Credit = (remaining_days / total_days) * per_connection_rate. Pro-rata applied. | Must NOT grant full-month credit for mid-cycle activation. |
| L1-WAL-144 | First-month rule — day 1 activation = full credit | CS §5 first-month rule | FULL, activation on day 1 of cycle | Credit = full per_connection_rate. | Must NOT pro-rate day-1 activation. |
| L1-WAL-145 | SETTLED CSP — rejected | CS §5 guard, INV-COMP-09 | SETTLED | 422, LOG_SETTLED_CSP_EVENT | Must NOT activate connection on SETTLED CSP. |
| L1-WAL-146 | Duplicate connection_id — no-op | CS §5 guard | Same connection_id already active | 200 no-op, LOG_DUPLICATE_CONNECTION_ACTIVATION | Must NOT double-count connection. |
| L1-WAL-147 | CSP not found | CS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create entitlement for unknown CSP. |
| L1-WAL-148 | Wrong source service | CS §5 auth | X-Source-Service: exit-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-149 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-increment stock. |

#### H-CS-02: CL_DEACTIVATION_INITIATED (from cl-svc)

Flag deactivating, pro-rata stock adjustment.

**§11 cross-ref:** CC-CS-04, CC-CS-05

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-150 | Deactivation flagged — stock NOT yet decremented | CS §5 CL_DEACTIVATION_INITIATED | FULL, active connection | connection flagged as deactivating. Stock NOT decremented yet (wait for CL_CONNECTION_DEACTIVATED). | Must NOT decrement stock at initiation. Must NOT stop credits immediately. |
| L1-WAL-151 | Pro-rata adjustment computed | CS §5 pro-rata | FULL, deactivation mid-cycle | Pro-rata adjustment calculated for partial cycle. Stored for final deactivation. | Must NOT grant full-cycle credit for partially active connection. |
| L1-WAL-152 | Connection not found — warning logged | CS §5 guard | Unknown connection_id | 200, LOG_UNKNOWN_CONNECTION_DEACTIVATION_INITIATED | Must NOT fail on unknown connection (eventual consistency). |
| L1-WAL-153 | SETTLED CSP — rejected | CS §5 guard, INV-COMP-09 | SETTLED | 422, LOG_SETTLED_CSP_EVENT | Must NOT process deactivation on SETTLED CSP. |
| L1-WAL-154 | CSP not found | CS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-155 | Wrong source service | CS §5 auth | X-Source-Service: exit-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-156 | Missing auth header | CS §5 auth | No X-Source-Service header | 403 | Must NOT process without source identification. |
| L1-WAL-157 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-flag deactivation. |

#### H-CS-03: CL_CONNECTION_DEACTIVATED (from cl-svc)

Stock decrement.

**§11 cross-ref:** CC-CS-06, CC-CS-07, ADV-CS-03

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-158 | Deactivation decrements stock | CS §5 CL_CONNECTION_DEACTIVATED | FULL, previously flagged connection | active_connection_stock decremented by 1. | Must NOT skip decrement. |
| L1-WAL-159 | Pro-rata adjustment applied | CS §5 | Connection deactivated mid-cycle with pro-rata from initiation | Pro-rata credit adjustment applied to entitlement. | Must NOT grant full credit for deactivated connection. |
| L1-WAL-160 | Phantom deactivation — connection never seen (ADV-CS-03) | CS §5 guard | connection_id never activated | 200, LOG_PHANTOM_DEACTIVATION, no earning adjustment | Must NOT decrement stock for untracked connection. Must NOT reverse credits. |
| L1-WAL-161 | Stock cannot go below zero | CS §5 guard | active_connection_stock=0 | 200, LOG_STOCK_FLOOR_REACHED, stock stays 0 | Must NOT allow negative stock. |
| L1-WAL-162 | SETTLED CSP — rejected | CS §5 guard, INV-COMP-09 | SETTLED | 422, LOG_SETTLED_CSP_EVENT | Must NOT process deactivation on SETTLED CSP. |
| L1-WAL-163 | CSP not found | CS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-164 | Wrong source service | CS §5 auth | X-Source-Service: exit-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-165 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-decrement stock. |

#### H-CS-04: CL_CSP_CHANGED (from cl-svc)

Stock transfer between CSPs.

**§11 cross-ref:** CC-CS-08, CC-CS-09

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-166 | Source CSP stock decremented | CS §5 CL_CSP_CHANGED | Source CSP: FULL, stock=5 | Source: stock=4. Earning adjustment for partial cycle. | Must NOT leave source stock unchanged. |
| L1-WAL-167 | Target CSP stock incremented | CS §5 CL_CSP_CHANGED | Target CSP: FULL | Target: stock incremented by 1. Pro-rata credit from transfer date. | Must NOT skip target increment. |
| L1-WAL-168 | Atomicity — both sides or neither | CS §5 transactional | Both CSPs exist | Source decrement + target increment in same transaction | Must NOT have partial transfer (one side without other). |
| L1-WAL-169 | Source CSP SETTLED — rejected | CS §5 guard | Source CSP: SETTLED | 422, LOG_CSP_TRANSFER_SOURCE_SETTLED | Must NOT transfer from SETTLED CSP. |
| L1-WAL-170 | Target CSP SETTLED — rejected | CS §5 guard | Target CSP: SETTLED | 422, LOG_CSP_TRANSFER_TARGET_SETTLED | Must NOT transfer to SETTLED CSP. |
| L1-WAL-171 | Source CSP not found | CS §5 guard | Unknown source csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create phantom source record. |
| L1-WAL-172 | Target CSP not found | CS §5 guard | Unknown target csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create phantom target record. |
| L1-WAL-173 | Wrong source service | CS §5 auth | X-Source-Service: exit-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-174 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-transfer. |

#### H-CS-05: EVALUATION_CYCLE_CLOSED (from evaluation-svc)

CORE: bonus computation. INV-COMP-04 binary. IQ tier. COMP_ENTITLEMENT_UPDATED(FINAL).

**§11 cross-ref:** EE-CS-02, ADV-CS-02, BV-CS-04, INV-COMP-04

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-175 | Bonus eligible: COMPLIANT + SS COMPLIANT (INV-COMP-04) | CS §5 EVALUATION_CYCLE_CLOSED | FULL, overall_quality_state=COMPLIANT, ss_domain_state=COMPLIANT | Bonus computed: recharge_count * tier_rate. COMP_ENTITLEMENT_UPDATED(FINAL) emitted. | Must NOT grant partial bonus. Must NOT grant bonus when either condition is false. |
| L1-WAL-176 | Not eligible: AT_RISK | CS §5, INV-COMP-04 | FULL, overall_quality_state=AT_RISK | No bonus credit. Base entitlement continues. | Must NOT issue bonus when overall_quality_state != COMPLIANT. |
| L1-WAL-177 | Not eligible: SS non-COMPLIANT | CS §5, INV-COMP-04 | FULL, overall_quality_state=COMPLIANT, ss_domain_state=AT_RISK | No bonus credit. Binary rule: both must be COMPLIANT. | Must NOT issue bonus when ss_domain_state != COMPLIANT. |
| L1-WAL-178 | BONUS_SUSPENDED blocks bonus | CS §5 | BONUS_SUSPENDED | No bonus regardless of quality state | Must NOT issue bonus when posture blocks it. |
| L1-WAL-179 | IQ tier determines rate | CS §5 IQ tier | FULL, COMPLIANT, iq_tier=TIER_2 | Bonus computed at TIER_2 rate (not TIER_1) | Must NOT apply wrong tier rate. |
| L1-WAL-180 | POSTURE_UNVERIFIED — base continues (BV-CS-04, INV-CS-13) | CS §5, INV-CS-13 | es_health_confirmed=false | POSTURE_UNVERIFIED flagged. Base payout continues (INV-COMP-01 unconditional). Posture changes deferred. | Must NOT block base payout for unverified posture. Must NOT apply posture changes without ES health. |
| L1-WAL-181 | SETTLED CSP — rejected | CS §5 guard, INV-COMP-09 | SETTLED | 422, LOG_SETTLED_CSP_EVENT | Must NOT process cycle close on SETTLED CSP. |
| L1-WAL-182 | CSP not found | CS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create entitlement for unknown CSP. |
| L1-WAL-183 | Wrong source service | CS §5 auth | X-Source-Service: exit-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-184 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-compute bonus. |

#### H-CS-06: ENFORCEMENT_POSTURE_UPDATED (from enforcement-svc)

Posture state machine (SM-CS-01 through SM-CS-07). ES health prerequisite (INV-CS-13).

**§11 cross-ref:** SM-CS-01 through SM-CS-07, ADV-CS-01, INV-CS-13

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-185 | FULL -> BONUS_SUSPENDED on RESTRICTED (SM-CS-01) | CS §3.2 T1 | FULL posture | posture=BONUS_SUSPENDED, active_triggers += RESTRICTED. COMP_POSTURE_CHANGED emitted. | Must NOT change wallet_state (BONUS_SUSPENDED has no wallet impact per PS T-32). |
| L1-WAL-186 | FULL -> FINANCIAL_HOLD on FPV_FLAGGED (SM-CS-02) | CS §3.2 T2 | FULL posture | posture=FINANCIAL_HOLD, hold computed. COMP_POSTURE_CHANGED emitted -> PS wallet_state=HOLD | Must NOT skip hold computation. |
| L1-WAL-187 | FULL -> PAYOUT_FROZEN on SUSPENDED (SM-CS-03) | CS §3.2 T3 | FULL posture | posture=PAYOUT_FROZEN. COMP_POSTURE_CHANGED -> PS wallet_state=FROZEN | Must NOT allow withdrawals in FROZEN. |
| L1-WAL-188 | Revert: highest remaining trigger wins (SM-CS-05) | CS §3.2 T7/T9, resolvePostureFromActiveTriggers | PAYOUT_FROZEN, triggers=[SUSPENDED, RESTRICTED], suspension lifts | posture=BONUS_SUSPENDED (not FULL — RESTRICTED still active) | Must NOT revert to FULL when other triggers remain active. |
| L1-WAL-189 | Precedence: FROZEN supersedes HOLD (SM-CS-07) | CS §3.2 severity | FINANCIAL_HOLD, new trigger=SUSPENDED | posture=PAYOUT_FROZEN | Must NOT remain at FINANCIAL_HOLD when SUSPENDED is active. |
| L1-WAL-190 | Revert to FULL — all triggers cleared | CS §3.2 T8 | BONUS_SUSPENDED, triggers=[RESTRICTED], RESTRICTED lifted | posture=FULL, active_triggers=[]. COMP_POSTURE_CHANGED emitted. | Must NOT stay at BONUS_SUSPENDED when no triggers remain. |
| L1-WAL-191 | ES health prerequisite (INV-CS-13) — deferred | CS §5, INV-CS-13 | es_health_confirmed=false | Posture change recorded but NOT applied. Deferred until ES_HEALTHY_CYCLE_CONFIRMED. | Must NOT apply posture changes without ES health confirmation. |
| L1-WAL-192 | SETTLED is terminal (SM-CS-06, ADV-CS-01) | CS §3.2 T10, INV-COMP-09 | SETTLED | 422, LOG_SETTLED_CSP_EVENT, no state change | Must NOT allow any mutation on SETTLED CSP. |
| L1-WAL-193 | CSP not found | CS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create entitlement for unknown CSP. |
| L1-WAL-194 | Wrong source service | CS §5 auth | X-Source-Service: cl-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-195 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT re-apply posture change. |

#### H-CS-07: ES_HEALTHY_CYCLE_CONFIRMED (from enforcement-svc)

Unlocks posture changes. Deferred posture applied.

**§11 cross-ref:** INV-CS-13, BV-CS-04

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-196 | ES healthy unlocks posture — no deferred changes | CS §5 ES_HEALTHY_CYCLE_CONFIRMED | FULL, es_health_confirmed=false, no deferred posture | es_health_confirmed=true. No posture change (nothing deferred). | Must NOT change posture when nothing is deferred. |
| L1-WAL-197 | ES healthy applies deferred posture change | CS §5 deferred posture | FULL, es_health=false, deferred: RESTRICTED trigger | es_health_confirmed=true. Deferred posture applied: BONUS_SUSPENDED. COMP_POSTURE_CHANGED emitted. | Must NOT leave deferred posture unapplied after ES health confirmed. |
| L1-WAL-198 | Multiple deferred posture changes — latest wins | CS §5 deferred posture | FULL, es_health=false, deferred: [RESTRICTED, then SUSPENDED] | es_health_confirmed=true. Highest severity applied: PAYOUT_FROZEN. | Must NOT apply lower severity when higher is deferred. |
| L1-WAL-199 | Already healthy — no-op | CS §5 guard | es_health_confirmed=true | 200 no-op | Must NOT re-process healthy confirmation. |
| L1-WAL-200 | SETTLED CSP — rejected | CS §5 guard, INV-COMP-09 | SETTLED | 422, LOG_SETTLED_CSP_EVENT | Must NOT process on SETTLED CSP. |
| L1-WAL-201 | CSP not found | CS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-202 | Wrong source service | CS §5 auth | X-Source-Service: cl-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-203 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT re-confirm ES health. |

#### H-CS-08: CI_SUPPORT_DISBURSEMENT_APPROVED (from ci-svc)

Validate amount <= cap. Emit COMP_INTERVENTION_SUPPORT_CREATED.

**§11 cross-ref:** CI-CS-01, CI-CS-02, CI-CS-03

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-204 | Approved disbursement within cap | CS §5 CI_SUPPORT_DISBURSEMENT_APPROVED | FULL, approved_amount=5000, cap=10000 | Validated. COMP_INTERVENTION_SUPPORT_CREATED emitted with amount=5000. | Must NOT emit without validation. |
| L1-WAL-205 | Approved amount exceeds cap — rejected | CS §5 cap guard | FULL, approved_amount=15000, cap=10000 | 422, LOG_CI_DISBURSEMENT_CAP_EXCEEDED | Must NOT emit COMP_INTERVENTION_SUPPORT_CREATED when over cap. |
| L1-WAL-206 | Cumulative cap check — previous disbursements counted | CS §5 cap guard | FULL, previous=7000, new=5000, cap=10000 | 422, LOG_CI_DISBURSEMENT_CAP_EXCEEDED (cumulative 12000 > 10000) | Must NOT ignore previous disbursements in cap check. |
| L1-WAL-207 | COMP_INTERVENTION_SUPPORT_CREATED emission content | CS §5 emission | Successful validation | Event contains: csp_id, amount, intervention_id, intervention_type. DomainEvent envelope complete. | Must NOT omit any required field. |
| L1-WAL-208 | SETTLED CSP — rejected | CS §5 guard, INV-COMP-09 | SETTLED | 422, LOG_SETTLED_CSP_EVENT | Must NOT process disbursement on SETTLED CSP. |
| L1-WAL-209 | CSP not found | CS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-210 | Wrong source service | CS §5 auth | X-Source-Service: exit-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-211 | Missing auth header | CS §5 auth | No X-Source-Service header | 403 | Must NOT process without source identification. |
| L1-WAL-212 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-emit intervention. |

#### H-CS-09: CUSTODY_CARRY_FEE_ACCRUED (CS-side) (from custody-svc)

CS-side carry fee into entitlement. Producer-owns-truth. RETRIEVAL_PENDING cap (P16c).

**§11 cross-ref:** CF-CS-01, CF-CS-02, INV-CS-14

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-213 | Carry fee recorded in CS entitlement | CS §5 CUSTODY_CARRY_FEE_ACCRUED | FULL posture, valid accrual | carry_fee_total updated in entitlement. Entitlement ledger entry CARRY_FEE. | Must NOT skip entitlement recording. |
| L1-WAL-214 | Producer-owns-truth — CS trusts custody-svc amount | CS §5 TRUTH-DERIVED | Any state | CS applies total_accrual exactly as received. No local re-computation. | Must NOT re-derive accrual amount. |
| L1-WAL-215 | RETRIEVAL_PENDING cap (P16c) — within cap | CS §5 P16c | carry_fee < P16c cap | Fee applied normally | Must NOT reject fees within cap. |
| L1-WAL-216 | RETRIEVAL_PENDING cap (P16c) — exceeds cap | CS §5 P16c | carry_fee would exceed P16c cap | Fee capped at P16c limit. LOG_CARRY_FEE_CAPPED. | Must NOT apply fee beyond P16c cap. |
| L1-WAL-217 | Locked cycle — fee forwarded | CS §5 locked cycle guard | Cycle already locked | Fee forwarded to next cycle. Locked entitlement unchanged. | Must NOT mutate locked cycle entitlement. |
| L1-WAL-218 | SETTLED CSP — rejected | CS §5 guard, INV-COMP-09 | SETTLED | 422, LOG_SETTLED_CSP_EVENT | Must NOT process carry fee on SETTLED CSP. |
| L1-WAL-219 | CSP not found | CS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-220 | Wrong source service | CS §5 auth | X-Source-Service: exit-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-221 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-accrue. |

#### H-CS-10: EXIT_TRIGGER_UPSIDE_PAUSE (from exit-svc)

Suspend bonus accrual during exit. COMMAND class.

**§11 cross-ref:** EX-CS-01, EX-CS-02

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-222 | Bonus accrual suspended | CS §5 EXIT_TRIGGER_UPSIDE_PAUSE | FULL, bonus accruing | bonus_accrual_suspended=true. No new bonus credits issued. Base payout continues (INV-COMP-01). | Must NOT suspend base payout. Must NOT stop connection credits. |
| L1-WAL-223 | COMMAND class — PS does not derive | CS §5 COMMAND class | Any state | CS applies command directly. Not derived from CS state. | Must NOT ignore command even if CS state suggests otherwise. |
| L1-WAL-224 | Already suspended — idempotent | CS §5 guard | bonus_accrual_suspended=true | 200 no-op | Must NOT toggle suspension off. |
| L1-WAL-225 | SETTLED CSP — rejected | CS §5 guard, INV-COMP-09 | SETTLED | 422, LOG_SETTLED_CSP_EVENT | Must NOT process on SETTLED CSP. |
| L1-WAL-226 | CSP not found | CS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-227 | Wrong source service | CS §5 auth | X-Source-Service: compensation-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-228 | Missing auth header | CS §5 auth | No X-Source-Service header | 403 | Must NOT process without source identification. |
| L1-WAL-229 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT re-suspend. |

#### H-CS-11: EXIT_TRIGGER_SETTLEMENT (CS-side) (from exit-svc)

Settlement computation. Path A (pre-lock) / Path B (post-lock). SETTLEMENT_LOCKED emission.

**§11 cross-ref:** SC-CS-01 through SC-CS-08, EX-CS-03, EX-CS-04

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-230 | Path A: pre-lock — settlement computed and locked | CS §5 EXIT_TRIGGER_SETTLEMENT | FULL, entitlement computed, rate card matches | Settlement amount computed. SETTLEMENT_LOCKED emitted with locked_amount. settlement_state=LOCKED. | Must NOT emit SETTLEMENT_LOCKED without computing entitlement. |
| L1-WAL-231 | Path A: rate card mismatch — rejected (SC-CS-01) | CS §5, Settlement Finality Rule | Entitlement on RC v1.0, current RC v1.1 | 422, SETTLEMENT_LOCKED NOT emitted, LOG_CS_SETTLEMENT_MISMATCH, re-derive | Must NOT emit SETTLEMENT_LOCKED with mismatched rate card. |
| L1-WAL-232 | Path B: post-lock correction emitted (SC-CS-02) | CS §5, Settlement Finality Rule | SETTLEMENT_LOCKED already emitted, error found | SETTLEMENT_CORRECTION_ISSUED with correction_event_id, correction_intent, approval_reference | Must NOT mutate original settlement_records. |
| L1-WAL-233 | Approval guard (SC-CS-03) | CS §4 emission guard | approval_reference=null | CORRECTION_PENDING_APPROVAL, no correction emitted | Must NOT emit correction without approval authority. |
| L1-WAL-234 | Multiple corrections cumulative (SC-CS-06) | CS §3.3 correction_records | Two corrections for same settlement | Both have unique correction_event_id, running_correction_total cumulative | Must NOT overwrite first correction with second. |
| L1-WAL-235 | Correction idempotency (SC-CS-07) | CS §7 | Same correction_event_id twice | 200, no duplicate | Must NOT create duplicate correction_records entry. |
| L1-WAL-236 | SETTLED CSP — rejected | CS §5 guard, INV-COMP-09 | SETTLED | 422, LOG_SETTLED_CSP_EVENT | Must NOT re-compute settlement on SETTLED CSP. |
| L1-WAL-237 | CSP not found | CS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create settlement for unknown CSP. |
| L1-WAL-238 | Wrong source service | CS §5 auth | X-Source-Service: cl-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-239 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-lock settlement. |

#### H-CS-12: EXIT_INITIATED (from exit-svc)

Record exit start, freeze entitlement.

**§11 cross-ref:** EX-CS-05, EX-CS-06

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-240 | Exit start recorded | CS §5 EXIT_INITIATED | FULL posture, no prior exit | exit_initiated=true, exit_reference_id recorded, exit_initiated_at timestamp set | Must NOT leave exit state unrecorded. |
| L1-WAL-241 | Entitlement frozen at exit | CS §5 freeze rule | FULL, mid-cycle entitlement | Entitlement snapshot frozen. No further credits accrue to this cycle. | Must NOT allow new credits to count toward frozen entitlement. |
| L1-WAL-242 | Base payout continues (INV-COMP-01) | CS §5, INV-COMP-01 | Post-exit initiation | Base payout NOT interrupted by exit initiation. | Must NOT suspend base payout at exit initiation. |
| L1-WAL-243 | SETTLED CSP — rejected | CS §5 guard, INV-COMP-09 | SETTLED | 422, LOG_SETTLED_CSP_EVENT | Must NOT process exit on SETTLED CSP. |
| L1-WAL-244 | Already in exit — no-op | CS §5 guard | exit_initiated=true | 200 no-op, LOG_DUPLICATE_EXIT_INITIATED | Must NOT re-freeze entitlement. |
| L1-WAL-245 | CSP not found | CS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-246 | Wrong source service | CS §5 auth | X-Source-Service: cl-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-247 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT re-initiate exit. |

#### H-CS-13: EXIT_STAGE_CHANGED (from exit-svc)

Track exit stage progression, preparatory flags at S3/S5.

**§11 cross-ref:** EX-CS-07, EX-CS-08, EX-CS-09

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-248 | Stage progression recorded | CS §5 EXIT_STAGE_CHANGED | exit_initiated=true, stage=S2 | exit_stage=S2 recorded with timestamp | Must NOT skip stage recording. |
| L1-WAL-249 | S3 preparatory flags set | CS §5 S3 flags | exit_initiated=true, stage=S3 | Preparatory flags for settlement computation set. Pre-settlement validation triggered. | Must NOT skip S3 preparatory flags. |
| L1-WAL-250 | S5 preparatory flags set | CS §5 S5 flags | exit_initiated=true, stage=S5 | Final settlement preparation flags set. Custody gate readiness checked. | Must NOT skip S5 preparatory flags. |
| L1-WAL-251 | Stage regression — rejected | CS §5 guard | exit_stage=S4, incoming stage=S2 | 422, LOG_EXIT_STAGE_REGRESSION | Must NOT allow backwards stage progression. |
| L1-WAL-252 | SETTLED CSP — rejected | CS §5 guard, INV-COMP-09 | SETTLED | 422, LOG_SETTLED_CSP_EVENT | Must NOT process stage change on SETTLED CSP. |
| L1-WAL-253 | CSP not found | CS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-254 | Wrong source service | CS §5 auth | X-Source-Service: cl-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-255 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT re-process stage change. |

#### H-CS-14: EXIT_COMPLETED (from exit-svc)

Terminal: ->SETTLED if not already. Final ledger close.

**§11 cross-ref:** EX-CS-10, EX-CS-11, INV-COMP-09

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-256 | Exit completed transitions to SETTLED | CS §5 EXIT_COMPLETED | Any non-SETTLED posture, exit_initiated=true | posture=SETTLED. Ledger closed. COMP_SETTLEMENT_STATUS_UPDATED emitted. | Must NOT leave CSP in non-SETTLED state after exit completion. |
| L1-WAL-257 | Final ledger close — no further credits | CS §5 ledger close | Post EXIT_COMPLETED | All ledger entries finalized. No new credits accepted. | Must NOT accept any credit after ledger close. |
| L1-WAL-258 | Already SETTLED — idempotent no-op | CS §5 guard | SETTLED | 200 no-op, LOG_ALREADY_SETTLED | Must NOT re-process exit completion. Must NOT re-close ledger. |
| L1-WAL-259 | COMP_POSTURE_CHANGED emitted for SETTLED | CS §5 emission | Transition to SETTLED | COMP_POSTURE_CHANGED(SETTLED) emitted -> PS processes accordingly | Must NOT skip posture emission on terminal transition. |
| L1-WAL-260 | Exit not initiated — rejected | CS §5 guard | exit_initiated=false | 422, LOG_EXIT_NOT_INITIATED | Must NOT complete exit that was never initiated. |
| L1-WAL-261 | CSP not found | CS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-262 | Wrong source service | CS §5 auth | X-Source-Service: cl-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-263 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT re-complete exit. |

#### H-CS-15: CI_TERMINATED_BY_EXIT (from exit-svc)

Close intervention tracking, no clawback.

**§11 cross-ref:** CI-CS-04, CI-CS-05

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-264 | Intervention tracking closed | CS §5 CI_TERMINATED_BY_EXIT | Active intervention for CSP | Intervention status=TERMINATED_BY_EXIT. No clawback of previously disbursed amounts. | Must NOT claw back disbursed intervention funds. |
| L1-WAL-265 | No clawback — explicit verification | CS §5 no-clawback rule | Intervention with disbursed=5000 | wallet_balance unchanged. No recovery_queue entry. | Must NOT create recovery entry for terminated intervention. |
| L1-WAL-266 | No active intervention — no-op | CS §5 guard | CSP with no active interventions | 200 no-op, LOG_NO_ACTIVE_INTERVENTION | Must NOT fail when no intervention to terminate. |
| L1-WAL-267 | SETTLED CSP — rejected | CS §5 guard, INV-COMP-09 | SETTLED | 422, LOG_SETTLED_CSP_EVENT | Must NOT process on SETTLED CSP. |
| L1-WAL-268 | CSP not found | CS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-269 | Wrong source service | CS §5 auth | X-Source-Service: cl-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L1-WAL-270 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-terminate intervention. |

#### H-CS-16: SETTLEMENT_EXECUTION_COMPLETE (from payment-svc)

Close settlement cycle, record outcome, ->SETTLED.

**§11 cross-ref:** SC-CS-08, EX-CS-12

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-271 | Settlement cycle closed | CS §5 SETTLEMENT_EXECUTION_COMPLETE | Non-SETTLED, settlement_state=LOCKED | settlement_state=EXECUTED. executed_at recorded. COMP_SETTLEMENT_STATUS_UPDATED emitted. | Must NOT leave settlement in LOCKED state after execution complete. |
| L1-WAL-272 | Outcome recorded — CLEAN | CS §5 | exitFinancialStatus=CLEAN | settlement_outcome=CLEAN, no residual due | Must NOT record residual for CLEAN settlement. |
| L1-WAL-273 | Outcome recorded — RESIDUAL_DUE | CS §5 | exitFinancialStatus=RESIDUAL_DUE | settlement_outcome=RESIDUAL_DUE, post_exit_recoverable_due recorded | Must NOT mark as CLEAN when residual exists. |
| L1-WAL-274 | Transition to SETTLED | CS §5 terminal | After execution complete | posture=SETTLED. Ledger closed. | Must NOT leave CSP in non-SETTLED state. |
| L1-WAL-275 | Already SETTLED — idempotent no-op | CS §5 guard | SETTLED | 200 no-op | Must NOT re-process execution complete on SETTLED. |
| L1-WAL-276 | CSP not found | CS §5 guard | Unknown csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT create records for unknown CSP. |
| L1-WAL-277 | Wrong source service | CS §5 auth | X-Source-Service: exit-svc | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller (must be payment-svc). |
| L1-WAL-278 | Idempotency — duplicate event_id | CS §7 | Same event_id + cspId | 200, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT double-close settlement. |

#### H-CS-17: GET /compensation/csp/{csp_id}/entitlement

Fields: posture, bonus_tier, bonus_ceiling, active_triggers[], earning_period_start, earning_period_end.

**§11 cross-ref:** §6B field conformance

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-279 | Returns exact §6B fields | CS §6B | FULL posture CSP | posture, bonus_tier, bonus_ceiling, active_triggers[], earning_period_start, earning_period_end | Must NOT return fields not in §6B. Must NOT omit any field. |
| L1-WAL-280 | Empty triggers array for FULL | CS §6B | FULL, no triggers | active_triggers=[] (empty array, not null) | Must NOT return null for active_triggers. |
| L1-WAL-281 | Response envelope present | CS §6B | Any state | data + metadata (data_freshness, last_updated_at, service="compensation-svc", version="v1") | Must NOT omit metadata block. |
| L1-WAL-282 | Entity not found | CS §6B | Non-existent csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT return 200 with empty data for non-existent CSP. |
| L1-WAL-283 | Entity ownership — cross-CSP blocked | CS §6B | CSP A reads CSP B's entitlement | 403 | Must NOT allow cross-CSP reads. |
| L1-WAL-284 | No state mutation on GET | CS §6B | Any state | State unchanged, no events emitted | Must NOT mutate on GET. |

#### H-CS-18: GET /compensation/csp/{csp_id}/earnings?cycle=

Fields: credit_id, credit_type, amount, event_ref, credited_at, cycle_id (paginated, cycle required).

**§11 cross-ref:** §6B field conformance

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-285 | Returns exact §6B fields per credit | CS §6B | CSP with credits | Per credit: credit_id, credit_type (RECHARGE/INTERVENTION/BONUS), amount, event_ref, credited_at, cycle_id. Paginated. | Must NOT include internal fields beyond §6B. |
| L1-WAL-286 | Cycle filter required | CS §6B | Request without cycle parameter | 400, LOG_CYCLE_PARAMETER_REQUIRED | Must NOT return all cycles when cycle not specified. |
| L1-WAL-287 | Pagination works correctly | CS §6B | CSP with >1 page of credits for cycle | First page returns page_size items + next cursor. | Must NOT return all records unpaginated. |
| L1-WAL-288 | Empty cycle — no credits | CS §6B | CSP with no credits for specified cycle | Empty array, 200 | Must NOT return 404 for empty cycle. |
| L1-WAL-289 | Entity not found | CS §6B | Non-existent csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT return 200 with empty data for non-existent CSP. |
| L1-WAL-290 | Entity ownership — cross-CSP blocked | CS §6B | CSP A reads CSP B's earnings | 403 | Must NOT allow cross-CSP reads. |
| L1-WAL-291 | No state mutation on GET | CS §6B | Any state | State unchanged, no events emitted | Must NOT mutate on GET. |

#### H-CS-19: GET /compensation/csp/{csp_id}/settlement-status

Fields: settlement_id, cycle_id, locked_amount, settlement_state, locked_at, executed_at, entitlement_breakdown (Ops-only).

**§11 cross-ref:** §6B field conformance

| Test ID | Scenario | Source Truth | Input State / Fixture | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-292 | Returns exact §6B fields for Ops | CS §6B | Ops JWT | settlement_id, cycle_id, locked_amount, settlement_state, locked_at, executed_at, entitlement_breakdown | Must NOT omit entitlement_breakdown. |
| L1-WAL-293 | Ops-only access — CSP App rejected | CS §6B | CSP role JWT | 403 — not Ops | Must NOT expose settlement internals to CSP App. |
| L1-WAL-294 | executed_at null when not yet executed | CS §6B | LOCKED settlement, not yet executed | settlement_state=LOCKED, executed_at=null | Must NOT fabricate executed_at. |
| L1-WAL-295 | Response envelope present | CS §6B | Ops JWT | data + metadata block | Must NOT omit metadata block. |
| L1-WAL-296 | Entity not found | CS §6B | Non-existent csp_id | 404, LOG_CSP_NOT_FOUND | Must NOT return 200 with empty data for non-existent CSP. |
| L1-WAL-297 | Entity ownership — Ops can read any CSP | CS §6B | Ops JWT for any csp_id | 200 with data | Must NOT block Ops from any CSP settlement data. |
| L1-WAL-298 | No state mutation on GET | CS §6B | Any state | State unchanged, no events emitted | Must NOT mutate on GET. |

---

### 4.3 Cross-Service Truth Tests (PS <-> CS chain)

| Test ID | Scenario | Source Truth | Input | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-299 | CS posture change propagates to PS wallet state | CS §5 -> COMP_POSTURE_CHANGED -> PS §5 | ENFORCEMENT_POSTURE_UPDATED(RESTRICTED) -> CS | CS: posture=BONUS_SUSPENDED, emits COMP_POSTURE_CHANGED. PS: wallet_state=ACTIVE (no change — BONUS_SUSPENDED has no wallet impact) | Must NOT change PS wallet_state for BONUS_SUSPENDED. |
| L1-WAL-300 | CS settlement lock propagates to PS wallet credit | CS §5 -> SETTLEMENT_LOCKED -> PS §5 | EXIT_TRIGGER_SETTLEMENT to CS | CS: emits SETTLEMENT_LOCKED with locked_amount. PS: wallet_balance credited, reserved_for_settlement set. | Must NOT have different amounts in CS locked_amount vs PS credit. |
| L1-WAL-301 | PS settlement complete closes CS | PS §5 -> SETTLEMENT_EXECUTION_COMPLETE -> CS §5 | Both tranches complete in PS | PS: emits SETTLEMENT_EXECUTION_COMPLETE. CS: posture=SETTLED, ledger closed. | Must NOT leave CS in non-SETTLED state after PS closes. |
| L1-WAL-302 | CS correction propagates to PS wallet | CS §5 -> SETTLEMENT_CORRECTION_ISSUED -> PS §5 | Post-lock error in CS | CS: emits correction. PS: credits wallet (PAYABLE) or defers recovery (RECOVERY_REQUIRED). | Must NOT silently drop correction. |

---

### 4.4 Adversarial Truth Tests

| Test ID | Scenario | Source Truth | Input | Expected | Forbidden Behavior |
|---|---|---|---|---|---|
| L1-WAL-303 | ADV-PS-01: Concurrent settlement + credit (optimistic lock) | PS §11.8 ADV-PS-01 | SETTLEMENT_LOCKED + COMP_INTERVENTION_SUPPORT_CREATED concurrent, same csp_id, liability > 0 | Both return 200. wallet_balance correct. liability_balance correct. INV-PAY-01 reconciliation passes. Version incremented exactly twice. | Must NOT corrupt wallet_balance under concurrent mutation. Must NOT skip liability auto-adjustment on either path. |
| L1-WAL-304 | ADV-PS-02: TRANCHE_2 before TRANCHE_1 | PS §11.8 ADV-PS-02 | TRANCHE_2 arrives while ACTIVE | 422, LOG_TRANCHE_ORDER_VIOLATION, no state change | Must NOT execute deposit settlement without TRANCHE_1 complete. |
| L1-WAL-305 | ADV-PS-03: Carry fee after settlement locked | PS §11.8 ADV-PS-03 | CUSTODY_CARRY_FEE_ACCRUED for locked cycle | 200, carry fee forwarded to next cycle, locked settlement unchanged | Must NOT mutate locked settlement line items. |
| L1-WAL-306 | ADV-CS-01: Posture change after SETTLED | CS §11.9 ADV-CS-01 | ENFORCEMENT_POSTURE_UPDATED for SETTLED CSP | 422, LOG_SETTLED_CSP_EVENT, posture unchanged | Must NOT apply posture to SETTLED CSP. |
| L1-WAL-307 | ADV-CS-02: Evaluation + exit concurrent | CS §11.9 ADV-CS-02 | EVALUATION_CYCLE_CLOSED + EXIT_TRIGGER_SETTLEMENT same csp_id | Per-CSP serialization. Exactly 1 SETTLEMENT_LOCKED. posture=SETTLED. No double-count, no deadlock. | Must NOT deadlock. Must NOT emit two SETTLEMENT_LOCKED events. |
| L1-WAL-308 | ADV-CS-03: Phantom deactivation | CS §11.9 ADV-CS-03 | CL_CONNECTION_DEACTIVATED for connection CS never saw | 200, LOG_PHANTOM_DEACTIVATION, no earning adjustment | Must NOT decrement stock for untracked connection. Must NOT reverse credits. |

---

## §5. Layer 2 — Backend Architecture Compliance Tests

These verify both services follow architecture discipline from the build specs' §2 (boundary prohibitions), §7 (idempotency), and the locked Scaffold patterns.

| Test ID | Rule | Trigger | Expected | Forbidden Behavior |
|---|---|---|---|---|
| L2-WAL-001 | snake_case in all wire payloads | Scan all @JsonProperty in PS + CS DTOs | Every value is snake_case | Must NOT have camelCase in any @JsonProperty value (e.g., "cycleId" instead of "cycle_id"). |
| L2-WAL-002 | DomainEvent envelope on every emitted event | Emit each of PS's 6 canonical events + CS's 7 canonical events | eventId, eventType, eventVersion, eventClass, eventTimestamp, sourceService, entityScope, entityId, partitionKey, aggregateType, actor, causationId, occurredAt — all present | Must NOT emit event with only business fields. |
| L2-WAL-003 | Idempotency on every consumed handler | Send same event_id twice to each PS handler (10) and CS handler (16) | Second: 200 no-op, LOG_DUPLICATE_EVENT_DISCARDED | Must NOT process duplicate event. Must NOT double-mutate state. |
| L2-WAL-004 | Auth on every handler | Send event with wrong X-Source-Service to each handler | 403, LOG_UNAUTHORIZED_INBOUND | Must NOT process from unauthorized caller. |
| L2-WAL-005 | Auth on every handler — missing header | Send event with no X-Source-Service | 403 | Must NOT process without source identification. |
| L2-WAL-006 | Guard exhaustiveness — every handler has terminal guard | Send any event to CLOSED (PS) or SETTLED (CS) entity | 200 no-op or 422 with specific log code | Must NOT have undefined behavior for terminal state input. |
| L2-WAL-007 | Transactional atomicity — state + event + audit in same tx | Trigger any state mutation | event_publication + state_store + audit_log all committed or all rolled back | Must NOT have state written without event. Must NOT have event without audit. |
| L2-WAL-008 | processed_events written in same tx | After any successful handler | processed_events row exists with correct event_id + partition_key | Must NOT process event without recording it. |
| L2-WAL-009 | §6B read endpoints — no state mutation | GET any read endpoint | State unchanged, no events emitted, no audit rows created | Must NOT mutate on GET. |
| L2-WAL-010 | §6B read endpoints — entity ownership | CSP A reads CSP B's data | 403 | Must NOT allow cross-CSP reads. |
| L2-WAL-011 | No cross-service DB reads | PS code inspection | Zero direct JDBC calls to CS database (or any other) | Must NOT read another service's state store. |
| L2-WAL-012 | INTERNAL events not routed externally | PS emits LIABILITY_AUTO_ADJUSTED, CS emits EVALUATION_CYCLE_STATE_CHANGED | Not in HttpRoutingPublisher dispatch | Must NOT dispatch INTERNAL events to external consumers. |
| L2-WAL-013 | Event authority — only authorized events emitted | PS emits only its 6 canonical events. CS emits only its 7. | Event authority check pass per ESR | Must NOT emit events owned by other services. |

---

## §6. Exit Criteria Checklist

### EC-1: Coverage completeness

- [ ] All 10 PS consumed event handlers have L1 test sections with >= 6 tests each
- [ ] All 3 PS commands have L1 test sections with >= 6 tests each
- [ ] All 3 PS read endpoints have L1 test sections with >= 6 tests each
- [ ] All 16 CS consumed event handlers have L1 test sections with >= 6 tests each
- [ ] All 3 CS read endpoints have L1 test sections with >= 6 tests each
- [ ] All 35 testable surfaces appear in §0.5 Coverage Map with test ID ranges
- [ ] No handler is summarized or combined — each has its own section

### EC-2: Mandatory test patterns per handler

- [ ] Every handler has a happy-path test
- [ ] Every handler has an idempotency test (duplicate event_id or idempotency_token)
- [ ] Every consumed event handler has auth tests (wrong source + missing header)
- [ ] Every handler has a SETTLED/CLOSED guard test (terminal state no-op)
- [ ] Every handler has a CSP-not-found test
- [ ] Domain-specific guards from spec are covered (locked cycle, stale effectiveAt, tranche ordering, etc.)

### EC-3: Cross-cutting verification

- [ ] Cross-service chain tests (CS posture -> PS wallet, CS settlement -> PS credit, PS complete -> CS settled, CS correction -> PS adjustment)
- [ ] All 6 adversarial scenarios tested (ADV-PS-01/02/03, ADV-CS-01/02/03)
- [ ] All 13 L2 architecture tests pass

### EC-4: Truth Gate

- [ ] All PS wallet states (ACTIVE, HOLD, FROZEN, SETTLING, CLOSED) tested with correct transitions
- [ ] All CS posture states (FULL, BONUS_SUSPENDED, FINANCIAL_HOLD, PAYOUT_FROZEN, SETTLED) tested
- [ ] All PS §11 test IDs mapped to L1 tests
- [ ] All CS §11 test IDs mapped to L1 tests
- [ ] Settlement finality (Path A / Path B) verified
- [ ] All forbidden behaviors confirmed absent

### EC-5: Architecture Gate

- [ ] snake_case scanner passes (L2-WAL-001)
- [ ] DomainEvent envelope complete on all 13 emitted events (L2-WAL-002)
- [ ] Idempotency verified on all 26 handlers (L2-WAL-003)
- [ ] Auth verified on all 26 handlers (L2-WAL-004/005)
- [ ] Terminal guard present on all handlers (L2-WAL-006)
- [ ] Transactional atomicity verified (L2-WAL-007/008)
- [ ] Read endpoints have zero side effects (L2-WAL-009)
- [ ] No cross-service DB reads (L2-WAL-011)
- [ ] INTERNAL events not routed (L2-WAL-012)

---

## §7. Test Data & Fixtures

### Seed entities

| Entity | State | Purpose |
|---|---|---|
| CSP-WAL-01 | PS: ACTIVE, CS: FULL | Happy path testing |
| CSP-WAL-02 | PS: HOLD, CS: FINANCIAL_HOLD | Hold/freeze testing |
| CSP-WAL-03 | PS: FROZEN, CS: PAYOUT_FROZEN | Frozen state testing |
| CSP-WAL-04 | PS: SETTLING, CS: SETTLED-pending | Exit settlement chain |
| CSP-WAL-05 | PS: CLOSED, CS: SETTLED | Terminal state testing |
| CSP-WAL-06 | PS: ACTIVE with liability > 0 | Auto-adjustment testing |
| CSP-WAL-07 | PS: ACTIVE, high balance | Concurrent mutation testing (ADV-PS-01) |
| CSP-WAL-08 | PS: ACTIVE, no bank account | Read endpoint empty state |
| CSP-WAL-09 | CS: FULL with credits | Earnings read testing |
| CSP-WAL-10 | CS: correction scenarios | Settlement correction chain |
| CSP-WAL-11 | CS: FULL, es_health_confirmed=false | ES health / deferred posture testing |
| CSP-WAL-12 | CS: FULL, active connections=5 | Connection stock testing |
| CSP-WAL-13 | CS: BONUS_SUSPENDED, triggers=[RESTRICTED] | Posture revert testing |
| CSP-WAL-14 | PS: ACTIVE, deposit_ledger populated | Deposit read + custody event testing |
| CSP-WAL-15 | CS: FULL, active intervention | CI termination testing |

### §6B Response fixtures (spec-derived)

```
fixtures/wallet/
  wallet-summary/
    active_with_bank.json         # ACTIVE, balance=10000, bank registered
    active_no_bank.json           # ACTIVE, no bank -> withdrawal_enabled=false
    hold_state.json               # HOLD -> withdrawal_blocked
    frozen_state.json             # FROZEN -> withdrawal_blocked
    zero_balance.json             # ACTIVE, balance=0
  earnings/
    cycle_with_settlement.json    # Settlement records present
    empty.json                    # New CSP — no settlements
  deposits/
    active_deposits.json          # DEVICE_RETURN_CREDIT with PENDING_SETTLEMENT
    post_settlement.json          # SETTLEMENT_RELEASE with SETTLED
  entitlement/
    full_entitlement.json         # FULL posture, bonus eligible
    suspended.json                # BONUS_SUSPENDED
    frozen.json                   # PAYOUT_FROZEN
  compensation-earnings/
    cycle_with_bonus.json         # RECHARGE + BONUS + INTERVENTION credits
    empty_cycle.json              # No credits
  settlement-status/
    locked.json                   # LOCKED, executed_at=null
    executed.json                 # EXECUTED, all timestamps
```

---

## Appendix: Automated CI Checks

**CI-01: snake_case scanner**
- Scan all @JsonProperty values in PS + CS modules
- Assert every value is snake_case
- Fail build on violation

**CI-02: §6B field conformance**
- PS: wallet-summary (11 fields), earnings (7 fields per item), deposits (8 fields per item)
- CS: entitlement (6 fields), earnings (6 fields per item), settlement-status (7 fields)
- Assert exact match — no extra, no missing
- Fail build on violation

**CI-03: DomainEvent envelope**
- PS: DEPOSIT_BALANCE_UPDATED, SETTLEMENT_EXECUTION_COMPLETE, ASSET_LIABILITY_SETTLED, WITHDRAWAL_INITIATED, WITHDRAWAL_COMPLETED, WITHDRAWAL_FAILED (6 canonical) + LIABILITY_AUTO_ADJUSTED (1 INTERNAL — verify NOT routed)
- CS: COMP_ENTITLEMENT_UPDATED, COMP_SETTLEMENT_STATUS_UPDATED, COMP_CONNECTION_CREDIT_ISSUED, COMP_INTERVENTION_SUPPORT_CREATED, SETTLEMENT_LOCKED, COMP_POSTURE_CHANGED, SETTLEMENT_CORRECTION_ISSUED (7 canonical)
- Assert full envelope on each
- Fail build on violation

---

**Signature:**

| Role | Name | Date | Sign |
|---|---|---|---|
| Test plan author | Mukul | | |
| Cross-reviewer | Adit | | |
| SD sign-off | Satyam | | |

---

*Wallet Module L1+L2 Test Strategy v2.0 | 2026-03-26 | Wiom Internal*
*Governed by: Testing Operating Model v1.3 | Module Test Strategy Template v1.0*
*Services: PS v1.4 + CS v1.3 | Track B Phase A (before codegen)*
*35 testable surfaces | 308 L1 tests + 13 L2 tests = 321 total*
*Not valid until Adit cross-review and Satyam sign-off.*
