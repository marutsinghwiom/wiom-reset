# Captive Portal Enforcement Spec v1.0

**Status:** LOCKED (defaults applied — pending engineering assessment OI-CPE-01/02/03)
**Date:** March 19, 2026
**Source:** OI-CAEO-04 (blocking), BDN-SYSTEM-01, CAEO v1.0
**Blocks:** Full CAEO integration with customer-facing surfaces
**Consumed by:** Device/Network Enforcement Layer (NetBox firmware + network infrastructure)

---

## §1 Purpose

When CAEO determines a customer's access state is BLOCKED (entitlement expired, no active recharge), the customer should see a captive portal (recharge prompt) instead of full internet access — but only when the underlying connection supply is ACTIVE (CL OS = ACTIVE).

This spec defines the technical path from CAEO access intent to captive portal enforcement on the NetBox device.

---

## §2 Scope

### What this spec governs

1. How CAEO_ACCESS_STATE_CHANGED translates to device-level enforcement
2. The captive portal activation/deactivation trigger contract
3. The minimum customer experience requirements during BLOCKED state
4. The fallback behavior when enforcement infrastructure is unreachable

### What this spec does NOT govern

1. CAEO state logic — governed by CAEO v1.0
2. Customer recharge payment flow — governed by CRV-SPEC-01
3. CL OS supply state — governed by CL OS v1.1
4. NetBox firmware implementation — engineering-owned
5. Captive portal UI/UX design — product-owned

---

## §3 Enforcement Truth Table

CAEO state + CL OS state determines enforcement action:

| CAEO State | CL OS State | Enforcement Action | Customer Experience |
|---|---|---|---|
| ENABLED | ACTIVE | No enforcement. Full internet. | Internet works normally |
| BLOCKED | ACTIVE | Captive portal active. DNS redirect to recharge page. | "Recharge to continue" portal. No usable internet. |
| BLOCKED | PAUSED | No enforcement needed. Supply-level cut. | Full cut. No internet. No portal. |
| BLOCKED_BY_SUPPLY | PAUSED | No enforcement needed. Supply-level cut. | "Service interrupted" message if device reachable. |
| ENABLED | PAUSED | No enforcement needed. Supply-level cut. | Full cut despite valid entitlement. |

**Key insight:** Captive portal is ONLY active when CAEO=BLOCKED AND CL_OS=ACTIVE. All other combinations either have full internet or full cut.

---

## §4 Enforcement Signal Flow

```
CAES emits CAEO_ACCESS_STATE_CHANGED
  ↓
  new_state = BLOCKED AND CL OS = ACTIVE?
    ↓ YES
  Enforcement layer activates captive portal for connection_id
    - DNS redirect to recharge page
    - All HTTP/HTTPS traffic redirected
    - Non-HTTP traffic dropped (no tunneling bypass)
    ↓
  new_state = ENABLED (customer recharges)?
    ↓ YES
  Enforcement layer deactivates captive portal
    - Full internet restored within P_CPE_ACTIVATION_LATENCY
    - No session restart required
```

### 4.1 Delivery Mechanism

| Approach | Description | Latency | Reliability |
|---|---|---|---|
| **Option A: Push via NetBox management channel** | CAES pushes state to NetBox via management API. NetBox firmware applies DNS redirect rules. | Low (seconds) | Depends on NetBox reachability |
| **Option B: Pull via periodic sync** | NetBox polls CAES for current access state per connection. Applies locally. | Higher (up to sync interval) | More resilient to intermittent connectivity |
| **Option C: Hybrid** | Push for immediate transitions + pull as fallback/reconciliation | Lowest effective | Highest resilience |

**Recommendation:** Option C (hybrid). Push for responsiveness, pull for eventual consistency.

**Engineering decision:** Implementation mechanism is engineering-owned per Scaffold v2.2 §9. This spec governs the contract (what triggers what), not the implementation (how the signal reaches the device).

---

## §5 Captive Portal Requirements

### 5.1 Minimum Display Requirements

When captive portal is active, the customer must see:

| Element | Required | Description |
|---|---|---|
| Service status | Yes | "Your internet service requires recharge" |
| Recharge action | Yes | Direct link/button to customer recharge payment flow |
| Plan information | Yes | Current plan details and recharge amount |
| Support contact | Yes | How to reach support if this is an error |
| Connection ID | No | For support reference (optional display) |

### 5.2 Bypass Prevention

| Bypass Vector | Mitigation |
|---|---|
| DNS over HTTPS (DoH) | Block known DoH endpoints |
| VPN tunneling | Block VPN protocols when portal active |
| Direct IP access | Redirect all HTTP(S), drop other protocols |
| DNS cache | Short TTL on redirect records |

### 5.3 Allowed Passthrough

Even when portal is active, the following must remain accessible:

| Domain | Reason |
|---|---|
| Payment gateway domains | Customer must be able to complete recharge |
| Wiom app API endpoints | Customer App must function for recharge + support |
| Emergency services | Regulatory requirement |

---

## §6 Parameters

| Parameter | Description | Default | Tier |
|---|---|---|---|
| P_CPE_ACTIVATION_LATENCY | Maximum time (seconds) from CAEO state change to portal activation/deactivation | 30 seconds (default) | Tier 3 |
| P_CPE_SYNC_INTERVAL | Pull sync interval (seconds) for fallback reconciliation | 60 seconds (default) | Tier 3 |
| P_CPE_PORTAL_TTL | DNS redirect TTL (seconds) | 30 seconds (default) | Tier 3 |

**Note:** These are operational parameters. Register in SPR v1.9 when this spec locks.

---

## §7 Invariants

| ID | Invariant |
|---|---|
| **INV-CPE-01** | Captive portal activates ONLY when CAEO=BLOCKED AND CL_OS=ACTIVE. No other combination triggers portal. |
| **INV-CPE-02** | Portal deactivation on CAEO=ENABLED must complete within P_CPE_ACTIVATION_LATENCY. Customer must not wait for internet after paying. |
| **INV-CPE-03** | Payment gateway domains must remain accessible through the portal. A portal that blocks recharge payment is a system defect. |
| **INV-CPE-04** | If enforcement infrastructure is unreachable, fail-open (allow internet). Better to give free access temporarily than to block a paying customer. |
| **INV-CPE-05** | Portal enforcement is per-connection, not per-device. A NetBox serving multiple connections must enforce portal state independently per connection. |

---

## §8 Failure Modes

| Failure | Behavior | Rationale |
|---|---|---|
| NetBox unreachable for push | Pull sync catches up at next interval | Eventual consistency |
| CAES unreachable for pull | NetBox retains last known state | Stale-safe: last known BLOCKED stays BLOCKED, last known ENABLED stays ENABLED |
| Portal page unreachable | Display offline recharge instructions | Graceful degradation |
| Payment gateway unreachable through portal | Escalate as platform incident (INC-SPEC-01) | Customer blocked from paying = P0 incident |

**Fail-open rule (INV-CPE-04):** If the enforcement layer cannot determine the current CAEO state AND the last known state is older than 2 × P_CPE_SYNC_INTERVAL, fail-open. Log the failure. This prevents indefinite blocking of paying customers due to infrastructure issues.

---

## §9 Open Items

| OI | Description | Owner | Blocking? |
|---|---|---|---|
| OI-CPE-01 | NetBox firmware capability assessment — can current NetBox hardware support DNS redirect + per-connection enforcement? | Engineering | Yes |
| OI-CPE-02 | P_CPE_ACTIVATION_LATENCY target — 30s achievable with current infra? | Engineering | Yes |
| OI-CPE-03 | Multi-connection NetBox enforcement isolation — technical feasibility | Engineering | Yes |
| OI-CPE-04 | Captive portal page hosting — CDN/edge or local on device? | Engineering + Product | No |
| OI-CPE-05 | Regulatory passthrough list — confirm emergency services domains | Legal | No |

---

## §10 Version History

| Version | Date | Status | Changes |
|---|---|---|---|
| v1.0 | March 19, 2026 | DRAFT | Initial. Truth table. Push/pull hybrid recommendation. 5 invariants. Fail-open rule. Bypass prevention. Source: OI-CAEO-04, BDN-SYSTEM-01. |

---

*Captive Portal Enforcement Spec v1.0 — DRAFT — March 19, 2026 — Wiom Internal*
