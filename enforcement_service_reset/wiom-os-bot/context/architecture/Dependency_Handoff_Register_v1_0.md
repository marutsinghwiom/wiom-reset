# Dependency Handoff Register v1.0

**Status:** ACTIVE
**Date:** March 23, 2026
**Purpose:** Track cross-service dependencies where one service's output is another service's input, but the producing service is not yet built in v1. Ensures architectural interfaces are registered even when implementation is deferred.
**Governed by:** RA v2.13, ESR v2.19, Routing Registry v1.10, Scaffold v2.16

---

## Governing Rules

**DHR-01 — Registration requirement:** Any event whose emitter or consumer is not built in v1 must be registered here. The event must still exist in RA, ESR, RR, and Scaffold — this register tracks the implementation gap, not the architectural gap.

**DHR-02 — Required: false enforcement:** All routing entries for unbuilt surfaces must carry `required: false`. Dispatch failure to an unbuilt surface must never block the emitting service.

**DHR-03 — V1 fallback:** For every entry, the "V1 Fallback" column must describe how the system operates without the unbuilt surface. If no fallback exists, the entry is a blocker and must be escalated.

**DHR-04 — Promotion path:** When a deferred surface is built, the entry moves from DEFERRED to ACTIVE. The routing entry is promoted to `required: true` if the consumer is critical. The version history records the promotion.

**DHR-05 — No silent dependencies:** Engineering may not create informal dependencies on unbuilt surfaces (e.g., polling a non-existent endpoint, hardcoding expected payloads). All cross-surface contracts flow through this register.

---

## Dependency Entries

### Entry 1: ZONE_SUPPLY_ACTION_REQUIRED

| Field | Value |
|---|---|
| Event | `ZONE_SUPPLY_ACTION_REQUIRED` |
| Emitter | CCS (Capacity & Coverage Service) — **built in v1** |
| Consumer | NS5 (Strategy & Operations Surface) — **not built in v1** |
| Event Class | FACT |
| Entity Scope | zone |
| Routing Required | false |
| RA Reference | RA v2.13 §5 Event Authority Registry |
| ESR Reference | ESR v2.19 §3.5 (CCS section) |
| RR Reference | RR v1.10 row #125 |
| Scaffold Reference | Scaffold v2.16 S12 (CCS emitted #22), NS5 consumed #1 |
| V1 Fallback | CCS emits the event. No consumer processes it. Supply gap signals are visible in projection layer / ops dashboard only. No automated strategy response. |
| Status | DEFERRED — NS5 not built in v1 |
| Promotion Trigger | NS5 service deployment. Upon deployment, evaluate `required: true` promotion. |

---

### Entry 2: ZONE_PIPELINE_STATUS

| Field | Value |
|---|---|
| Event | `ZONE_PIPELINE_STATUS` |
| Emitter | NS5 (Strategy & Operations Surface) — **not built in v1** |
| Consumer | CCS (Capacity & Coverage Service) — **built in v1** |
| Event Class | FACT |
| Entity Scope | zone |
| Routing Required | false |
| RA Reference | RA v2.13 §5 Event Authority Registry |
| ESR Reference | ESR v2.19 §3.5a (NS5 section) |
| RR Reference | RR v1.10 row #126 |
| Scaffold Reference | Scaffold v2.16 NS5 emitted #1, S12 (CCS consumed #14) |
| V1 Fallback | Event is never emitted. CCS operates without pipeline intelligence. Zone supply decisions rely solely on observed telemetry and connection state — no forward-looking pipeline data. |
| Status | DEFERRED — NS5 not built in v1 |
| Promotion Trigger | NS5 service deployment. Upon deployment, CCS begins consuming pipeline status for supply gap analysis. |

---

## Summary

| Metric | Count |
|---|---|
| Total entries | 2 |
| DEFERRED entries | 2 |
| ACTIVE entries | 0 |
| Blocked entries | 0 |

---

## Version History

| Version | Date | Status | Changes |
|---|---|---|---|
| v1.0 | March 23, 2026 | ACTIVE | Initial register. 2 entries: ZONE_SUPPLY_ACTION_REQUIRED (CCS → NS5, deferred), ZONE_PIPELINE_STATUS (NS5 → CCS, deferred). Both related to NS5 strategy-ops-svc not built in v1. |

---

*Dependency Handoff Register v1.0 | March 23, 2026 | ACTIVE | Wiom Internal*
