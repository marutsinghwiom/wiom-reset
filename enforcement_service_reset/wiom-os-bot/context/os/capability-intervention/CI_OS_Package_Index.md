# CI OS v1.0 — Document Package Index

**Package date:** March 15, 2026
**Package status:** ALL DOCUMENTS LOCKED
**Produced by:** Wiom Architecture Governance

---

## Package Contents

| # | Document | File | Version | Status | Lines |
|---|---|---|---|---|---|
| 1 | Capability Intervention OS | Capability_Intervention_OS_v1_0_LOCKED.md | v1.0 | LOCKED | 520 |
| 2 | SPR Amendment | SPR_Amendment_v1_6_LOCKED.md | v1.6 | LOCKED | 220 |
| 3 | RA Amendment | RA_Amendment_v2_5_LOCKED.md | v2.5 | LOCKED | 115 |
| 4 | ESR Amendment | ESR_Amendment_v2_5_LOCKED.md | v2.5 | LOCKED | 279 |
| 5 | Enforcement OS Amendment | Enforcement_OS_Amendment_v1_6_LOCKED.md | v1.6 | LOCKED | 117 |
| 6 | Compensation OS Amendment | Compensation_OS_Amendment_v1_8_LOCKED.md | v1.8 | LOCKED | 113 |
| 7 | D&A OS Amendment | DAS_Amendment_v1_3_LOCKED.md | v1.3 | LOCKED | 103 |
| 8 | OS Execution Tracker | OS_Execution_Tracker_v2_18.md | v2.18 | CURRENT | — |

---

## What Each Document Contains

**1. Capability Intervention OS v1.0** — Full 13-section OSTF. 5 states. 14 invariants. 9 SPR parameters (P101–P109). 6 consultant review rounds. Governs the structured recovery lifecycle from Enforcement OS trigger through intervention, recovery monitoring, and terminal outcome.

**2. SPR Amendment v1.6** — 9 new parameters P101–P109. P104 Constitutional-tier (financial support hard ceiling — cannot change without OS amendment). Global parameter count: P100 → P109.

**3. RA Amendment v2.5** — CIS (Capability Intervention Service) registered. 9 events added to EA-01 (1 Enforcement OS + 8 CIS). Canonical event count: 47 → 56.

**4. ESR Amendment v2.5** — Full payload schemas for all 9 new events. CIS-ESR-01/02/03 governing constraints. D&A and Compensation OS consumption rules.

**5. Enforcement OS Amendment v1.6** — CAPABILITY_RESET_TRIGGERED added as new outbound event. Trigger rule and is_relapse flag defined. CI_RECOVERY_CONFIRMED → RESET_CLEARED consumption chain locked.

**6. Compensation OS Amendment v1.8** — INTERVENTION_SUPPORT disbursement type added. compliant_bonus_ceiling derivability confirmed. COMP_INTERVENTION_SUPPORT_CREATED outbound event defined.

**7. D&A OS Amendment v1.3** — CI_ROUTING_TAPER_ACTIVE / CI_ROUTING_TAPER_LIFTED consumption rules. Dual taper source tracking (CI OS + Enforcement OS tapers coexist). routing_exposure_cap_ratio units throughout.

---

## Architecture Summary

| Element | Value |
|---|---|
| OS states | 5 (CAPABILITY_RESET, INTERVENTION_ACTIVE, PROLONGED_INTERVENTION, RECOVERY_CONFIRMED, CI_EXIT_RECOMMENDED) |
| Invariants | 14 (INV-CI-01 through INV-CI-14) |
| SPR parameters | 9 (P101–P109) |
| New canonical events | 9 (1 ES + 8 CIS) |
| System total events | 56 |
| Financial support hard ceiling | P104 = 0.70 × compliant_bonus_ceiling (Constitutional-tier) |
| Routing taper scope | New connection assignments only — existing base unaffected |
| Trigger owner | Enforcement OS (CAPABILITY_RESET_TRIGGERED) |
| Terminal success | CI_RECOVERY_CONFIRMED → Enforcement OS emits RESET_CLEARED |
| Terminal failure | CI_EXIT_RECOMMENDED → Exit OS initiates exit lifecycle |
| Recurrence rule | Second NON_COMPLIANT relapse → immediate CI_EXIT_RECOMMENDED (no new record) |
| Service abbreviation | CIS (Capability Intervention Service) |

---

## Key Architectural Decisions Locked

| Decision | Rule |
|---|---|
| Trigger ownership | Enforcement OS is sole emitter of CAPABILITY_RESET_TRIGGERED. Quality OS measures; Enforcement OS decides. |
| RESET_CLEARED emitter | CI OS emits CI_RECOVERY_CONFIRMED. Enforcement OS emits RESET_CLEARED. CI OS does not emit enforcement posture facts. |
| Record immutability | RECOVERY_CONFIRMED is terminal. Relapse creates a new record. Closed records are never reopened. |
| Extension limit | One extension only (PROLONGED_INTERVENTION). INV-CI-07. |
| Financial cap | financial_support ≤ P103 × compliant_bonus_ceiling AND ≤ P104 (Constitutional hard ceiling). |
| Routing taper | Applies to new assignment flow only. Existing connections unaffected. |
| Recurrence | Relapse = NON_COMPLIANT (not AT_RISK) within P108 cycles. Second relapse = immediate CI_EXIT_RECOMMENDED. |
| Ops boundary | Ops executes support actions. Ops does not trigger state transitions. INV-CI-06. |

---

## Build Sequence After Lock

```
CIS added to engineering scaffold
↓
SRS build spec dry run (parallel — OI-SR-03 through OI-SR-09)
CIS build spec dry run (OI-CI-06 already resolved by SPR v1.6)
↓
CIS service build (same process as CLS)
↓
CIS + Enforcement OS integration test
CIS + D&A OS routing taper integration test
CIS + Compensation OS disbursement integration test
```

---

*CI OS v1.0 Package — LOCKED — March 15, 2026 — Wiom Internal*
