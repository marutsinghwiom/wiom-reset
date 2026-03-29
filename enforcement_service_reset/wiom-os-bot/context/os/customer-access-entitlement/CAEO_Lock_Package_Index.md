# CAEO Lock Package — March 19, 2026

**Lock Decision:** Founder-locked
**Package Contents:** 2 documents, locked concurrently
**Binding Decision:** BDN-SYSTEM-01 — CSP recharge governs connection lifecycle; customer recharge governs customer access entitlement on an active connection.

---

## Documents in This Package

| # | Document | Type | Version | Status |
|---|---|---|---|---|
| 1 | Customer Access Entitlement OS (CAEO) | OS (OSTF, 13 sections) | v1.0 | LOCKED |
| 2 | CRV-SPEC-01 — Customer Recharge Validator Surface Spec | Surface spec (12 sections) | v1.0 | LOCKED |

---

## CAEO v1.0 — Summary

**What it governs:** Resolved customer access state on active connections. Answers "does this customer have internet right now?" from two inputs: entitlement validity + supply availability.

| Dimension | Count |
|---|---|
| States | 3 (ENABLED, BLOCKED, BLOCKED_BY_SUPPLY) |
| Transitions | 7 + T1-edge |
| Levers | 4 |
| Invariants | 12 |
| Trade-offs | 5 |
| Proposed ESR events | 5 (TBD numbering) |
| Proposed SPR parameters | 2 (TBD numbering) |
| Proposed RA additions | 1 service (CAES) + 1 named surface (CUSTOMER_RECHARGE_VALIDATOR) |
| Open items | 7 (1 resolved: OI-CAEO-01) |
| Consultant review rounds | 2 (15 fixes total) |

---

## CRV-SPEC-01 v1.0 — Summary

**What it governs:** Canonicalization bridge from payment gateway to Wiom event bus. Translates gateway-native payment events into 3 canonical Fact events consumed by CAES.

| Dimension | Count |
|---|---|
| Events emitted | 3 (CUSTOMER_RECHARGE_CONFIRMED, CUSTOMER_RECHARGE_EXPIRED, CUSTOMER_PAYMENT_REVERSED) |
| Invariants | 8 |
| Validation rules | 14 (V-01 through V-31) |
| Parameters | 2 (P_CRV_EXPIRY_CHECK_INTERVAL, P_CRV_CLOCK_SKEW_TOLERANCE) |
| Open items | 5 (1 resolved: OI-CRV-02) |
| Consultant review rounds | 1 (2 fixes) |

**Key locked decisions:**
- Canonicalization only — no business logic (INV-CRV-01)
- CRV owns expiry detection via scheduled check (INV-CRV-08)
- No canonical state; operational scheduling state only (INV-CRV-03)

---

## Registry Impact (Proposed — requires separate amendment approval)

### ESR (currently v2.6, 64 events)

| Event | Emitter | Class |
|---|---|---|
| CUSTOMER_RECHARGE_CONFIRMED | CUSTOMER_RECHARGE_VALIDATOR | Fact |
| CUSTOMER_RECHARGE_EXPIRED | CUSTOMER_RECHARGE_VALIDATOR | Fact |
| CUSTOMER_PAYMENT_REVERSED | CUSTOMER_RECHARGE_VALIDATOR | Fact |
| CAEO_ACCESS_STATE_CHANGED | CAES | Fact |
| CUSTOMER_ENTITLEMENT_EXTENDED | CAES | Fact |

Proposed count: 64 → 69 (+5). Final numbers at ESR amendment lock.

### SPR (currently v1.7, P1–P121)

| Parameter | OS/Spec | Tier | Default |
|---|---|---|---|
| P_CAEO_GRACE_WINDOW | CAEO v1.0 | Operational | 0 seconds |
| P_CAEO_EXTENSION_THRESHOLD | CAEO v1.0 | Operational | 1800 seconds |
| P_CRV_EXPIRY_CHECK_INTERVAL | CRV-SPEC-01 | Operational | 60 seconds |
| P_CRV_CLOCK_SKEW_TOLERANCE | CRV-SPEC-01 | Operational | 30 seconds |

Proposed count: P121 → P125 (+4). Final P-numbers at SPR amendment lock.

### RA (currently v2.6, 13 services)

| Addition | Type |
|---|---|
| Customer Access Entitlement Service (CAES) | Service (14th) |
| CUSTOMER_RECHARGE_VALIDATOR | Named system surface (2nd) |
| CustomerAccessStateStore | State store (connection_id) |

---

## Cross-OS Amendment Requirements (Open Items)

These amendments must be produced before full system integration:

| Target | Amendment Needed | Blocking? |
|---|---|---|
| SR OS v1.0 | Add CAEO_ACCESS_STATE_CHANGED as reads-from (mandatory classification input, not sole classifier) | Yes |
| Visibility OS v1.2 | Add CAEO_ACCESS_STATE_CHANGED + CUSTOMER_ENTITLEMENT_EXTENDED as consumer events | Yes |
| Device/Network Enforcement Layer | Define technical path from CAEO access intent to captive portal enforcement on NetBox | Yes |
| Quality OS v1.8 | Confirm CL OS PAUSED handling covers BLOCKED_BY_SUPPLY scenario | No — clarification |
| Navigation Guide | Add CAEO for customer access questions | No |

---

## Architecture Hierarchy

```
Payment Gateway (external)
    ↓ webhook
CUSTOMER_RECHARGE_VALIDATOR (CRV-SPEC-01)
    ↓ CUSTOMER_RECHARGE_CONFIRMED / EXPIRED / REVERSED
CAES (CAEO v1.0) ← CL OS (supply truth)
    ↓ CAEO_ACCESS_STATE_CHANGED / CUSTOMER_ENTITLEMENT_EXTENDED
    ├→ SR OS (classification input)
    ├→ Visibility OS / RMS (customer app rendering)
    └→ Device/Network Enforcement Layer (captive portal)
```

---

## One-Line Lock Statement

> **CAEO is locked as the sole authority for resolved customer access state on active connections, with CUSTOMER_RECHARGE_VALIDATOR (CRV-SPEC-01) retained as a canonicalization-only customer payment surface because the current Payment & Settlement OS is CSP-settlement-only.**

---

*CAEO Lock Package — March 19, 2026 — Wiom Internal*
