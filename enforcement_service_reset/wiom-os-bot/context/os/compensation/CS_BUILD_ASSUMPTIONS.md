# Compensation Service (CS) — Build Assumptions & Open Questions

**Date:** March 27, 2026
**Context:** CS is the second service built on v2.1 patterns. CS is upstream of PS (emits SETTLEMENT_LOCKED, COMP_POSTURE_CHANGED, etc.)
**Build Spec:** CS Build Spec v1.4 (APPROVED — already v2.1 aligned)
**Status:** PENDING SD REVIEW

---

## Questions & Answers

### Q1: Spec version — already v2.1?
**Question:** Does CS v1.4 need execution-layer update like PS did (v1.4 → v1.5)?
**Answer:** No. CS v1.4 is already fully v2.1 aligned. The v1.3 → v1.4 delta was the execution-layer migration. Cover page references Backend Architecture v2.1, CEF v2.0. All namastack/Permit.io/ReplayAwareOutbox patterns present. Zero stale Modulith references.
**Assumption:** Build directly from v1.4 — no spec update needed.

### Q2: Column-level DDL gap
**Question:** §9 provides explicit DDL only for processed_events. The 4 business tables (entitlements, credits, settlement_records, correction_records) have PKs and purposes but no column-level DDL.
**Answer:** Derive column schemas from §3 state model + §4 event payloads + §5 handler mutation descriptions. This is how PS was also built.
**Assumption:** Column schemas will be derived from spec sections. Flag any ambiguity during build.

### Q3: Rate Card parameters (RC-01 through RC-07)
**Question:** CS computes base payout (RC-01), bonus rates (RC-02), and carry fee debits (RC-03). These are Constitutional (Tier 1) parameters in SPR §16. How are they loaded?
**Answer:** Application config, loaded at startup, forward-effective only (INV-COMP-09). No runtime SPR API call.
**Assumption:** Rate card values externalized in application.yml with sensible defaults. Config reload requires restart. Forward-effective: new rates apply only to cycles starting after reload.

### Q4: Settlement lock trigger
**Question:** What triggers SETTLEMENT_LOCKED? Is it a scheduled batch or event-driven?
**Answer:** Per spec §4.5 and §5 (EXIT_TRIGGER_SETTLEMENT handler + settlement finality rule): settlement is triggered by the earning period closure cycle. The spec doesn't define a scheduler for regular settlement — it defines EXIT_TRIGGER_SETTLEMENT for exit paths and implies regular settlement cycles are timer-driven.
**Assumption:** Provide a settlement batch processor (similar to PS withdrawal batch) with configurable cron for regular settlement cycles + EXIT_TRIGGER_SETTLEMENT for exit paths.
**Pending input:** Exact settlement cycle frequency (weekly? bi-weekly? monthly?).

### Q5: Consumer-side partition re-keying (CLS events)
**Question:** CLS events use connection_id as partition_key. CS needs per-csp ordering. How?
**Answer:** §2D explicitly addresses this: "CLS events (connection_id) re-keyed to csp_id." CS must look up the csp_id for a connection_id and use csp_id as the local ordering/dedup key.
**Assumption:** CS maintains a connection-to-csp mapping (from CL_CONNECTION_ACTIVATED events). Lookup on every CLS event to derive csp_id for processed_events partition_key.

### Q6: ES_HEALTHY_CYCLE_CONFIRMED dependency
**Question:** INV-COMP-13 requires ES health confirmation before posture changes. What if ES_HEALTHY_CYCLE_CONFIRMED never arrives?
**Answer:** Spec §5 ENFORCEMENT_POSTURE_UPDATED handler explicitly handles: if es_health_confirmed = false → flag POSTURE_UNVERIFIED, defer posture change, base continues. Auto-resolves when ES_HEALTHY_CYCLE_CONFIRMED arrives.
**Assumption:** Deferred posture changes stored in a pending queue. Applied when ES health arrives.

### Q7: Correction authority
**Question:** SETTLEMENT_CORRECTION_ISSUED requires approval_reference (INV-COMP-11). Who provides this?
**Answer:** External approving authority — outside CS scope. CS validates approval_reference is non-null. If null → CORRECTION_PENDING_APPROVAL + ops alert, correction NOT emitted.
**Assumption:** approval_reference is an opaque string (e.g., ticket ID from ops tool). CS validates presence only, not content.

### Q8: CS ↔ PS integration
**Question:** CS emits SETTLEMENT_LOCKED → PS consumes. PS emits SETTLEMENT_EXECUTION_COMPLETE → CS consumes. This is a bidirectional dependency. How do we test in isolation?
**Answer:** Each service stubs the other's events using ESR v2.20 DTOs. Integration tests run when both services exist. Chain Integration Test Spec v2.0 covers this (Chain 4: Economic Spine).
**Assumption:** CS build includes stubbed PS responses for SETTLEMENT_EXECUTION_COMPLETE consumption. Real integration deferred.

---

## Structural Assumptions

| # | Assumption | Source |
|---|---|---|
| SA-1 | All event emission via ReplayAwareOutbox.schedule() | CEF v2.0 §3.3 / CLAUDE.md Rule 9 |
| SA-2 | processed_events PK = (event_id, partition_key), 5 status values | CEF v2.0 §4.2 |
| SA-3 | Permit.io PDP for routed event auth | CEF v2.0 §5.1 |
| SA-4 | No ingress (CEF §11 = NO for CS) | Spec §0, §2D.6 |
| SA-5 | compensation_audit_log with csp_id relationship-context | CEF v2.0 §6.3 |
| SA-6 | CLS events re-keyed from connection_id → csp_id | Spec §2D.2, §11.8 EX-CS-14 |
| SA-7 | Rate card loaded from config, forward-effective only | INV-COMP-09 |
| SA-8 | SETTLED is terminal — all handlers check first | INV-COMP-09 |

---

## Deferred Decisions

| # | Decision | When needed |
|---|---|---|
| DD-1 | Settlement cycle frequency (regular, non-exit) | Before production |
| DD-2 | Correction approval authority system (ops tool integration) | When correction workflow is built |
| DD-3 | CS ↔ PS chain integration test | When both services deployed together |
| DD-4 | Connection-to-CSP mapping persistence strategy | During build — may need dedicated lookup table |

---

*CS Build Assumptions | March 27, 2026 | Mukul + Claude*
