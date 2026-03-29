# RH-SPEC-02 — CSP Query & Request Handling Flow Spec v0.1

**Status:** LOCKED
**Date:** March 15, 2026
**Type:** Flow spec — not a full OS. Governs CSP-initiated actions that are not execution tasks.
**Intake surface:** CSP App (primary) + Trust line (for items that cannot be self-served).
**Trust line role:** Intake surface only — receive, classify, acknowledge, route. Not executor.

---

## §1 Purpose

CSPs have queries, service requests, and feedback that are not execution tasks (tasks are governed by the task engine and CI OS / SR OS). Without a governed path for these, all CSP queries go to WhatsApp and field coordinators — human discretion replaces system governance.

**What it governs:** CSP-initiated information queries (read-only), service requests (action-requiring), and feedback and appeals.

**What it does NOT govern:**
- CSP execution tasks — task engine / CSP App task feed
- Platform incidents reported by CSPs — INC-SPEC-01
- CSP exit — Exit OS v1.6
- Capability intervention — CI OS v1.0

**Governing principle:**

> CSP_QUERY paths are read-only. They never open workflow state. CSP_REQUEST paths produce a routing outcome (ROUTED, REJECTED, or PENDING) and may delegate to downstream OS lifecycles for final completion. These must be implemented as separate code paths.

**Trust line scope:**

> Trust line handles CSP-side flows (RH-SPEC-02 and INC-SPEC-01). Trust line is not involved in customer-side flows (RH-SPEC-01). Trust line is intake surface only — receive, classify, acknowledge, route. Trust line does not execute, does not modify system state, does not make discretionary decisions.

**Appeals invariant (locked):**

> Appeal review may only confirm system correctness or identify a system error. If a system error is confirmed, the correction is applied through a canonical OS correction event — not through manual editing. Appeal review may never override a correct system computation.

---

## §2 CSP_QUERY Domain

Read-only. No workflow state opened. Platform-resolved via CSP App or Trust line.

| Code | Query type | Data source | Notes |
|---|---|---|---|
| Q-01 | Earnings balance | Compensation OS | Current entitlement state |
| Q-02 | Settlement status | Payment OS | Current and historical settlement cycles |
| Q-03 | Deposit balance | Payment OS | Current deposit pool balance |
| Q-04 | SLA standing | Quality OS via Visibility OS | Role-appropriate visibility per Visibility OS v1.2 |
| Q-05 | Task history | Task engine | Completed and in-progress tasks |
| Q-06 | Connection stock | CL OS / D&A OS | Current active connections assigned |
| Q-07 | Enforcement posture | Enforcement OS via Visibility OS | Role-appropriate visibility per Visibility OS v1.2 |
| Q-08 | Deduction explanation | Compensation OS + Payment OS | Why a specific deduction occurred |

### 2.1 Query resolution rule

All queries produce exactly one outcome:
- **RESOLVED** — data returned to CSP
- **UNAVAILABLE** — data cannot be retrieved (system error) — Trust line escalates to platform engineering if persistent
- **REDIRECTED** — query reveals an actionable issue that belongs in a different flow. Example: Q-08 deduction explanation reveals a disputed calculation → redirected to F-01 (earnings dispute appeal). The redirect is the outcome; the CSP must initiate the new flow themselves.

Queries never create tasks, never open complaint records, never trigger OS state changes. REDIRECTED is a routing hint to the CSP — it does not automatically open a new record.

---

## §3 CSP_REQUEST Domain

Action-required. May create workflow state. Executor varies by request type.

| Code | Request type | Executor | Cross-OS interface | v1 scope |
|---|---|---|---|---|
| R-01 | NetBox pickup (new device) | Asset Custody OS v1.4 + Wiom Ops dispatch | ACS REQUESTED state entry point | Yes |
| R-02 | NetBox return | Asset Custody OS RETURN states | ACS RETURN_INITIATED entry point | Yes |
| R-03 | NetBox swap (faulty device) | Wiom Ops + Asset Custody OS | ACS handles device swap lifecycle | Yes |
| R-04 | Withdrawal request | Payment OS v1.5 withdrawal CTA | Payment OS withdrawal workflow | Yes |
| R-05 | Technician delegation setup | CSP App platform | Delegation layer in CSP App | Yes |
| R-06 | CSP profile update (contact details, address) | Platform | Account record | Yes |
| R-07 | Training / support resource request | Trust line receives → routes to Wiom Ops training queue. Trust line is intake only — Wiom Ops is executor. | — | Yes |

### 3.1 R-01 device request routing

R-01 (NetBox pickup) routes to Asset Custody OS v1.4 via the new REQUESTED state:

```
CSP submits R-01 via CSP App or Trust line
  ↓
RH-SPEC-02 intake routes to ACS
  ↓
ACS creates REQUESTED record
  ↓
Capacity OS cap check (REQUESTED → APPROVED or REJECTED)
  ↓
Wiom Ops dispatches on APPROVED
  ↓
CSP confirms receipt → CUSTODIED
```

### 3.2 Device request distinction

> Customer-side device workflows (swap, return) are deferred from RH-SPEC-01 to v2 because they require field execution coordination between customer premises and Wiom logistics. CSP-side device requests (R-01, R-02, R-03) are included in v1 because the CSP is already the operational executor — they are initiating and executing the same physical action.

---

## §4 Feedback & Appeals Domain

All feedback and appeals flow through Trust line. Trust line receives, classifies, routes to Wiom Ops for review.

| Code | Type | Executor | Outcome constraints |
|---|---|---|---|
| F-01 | Earnings / deduction dispute | Trust line → Wiom Ops review | Appeal invariant applies — review confirms or finds system error. No manual override. |
| F-02 | SLA measurement appeal | Trust line → Wiom Ops review | Appeal invariant applies. Quality OS measurement may not be manually reversed. |
| F-03 | Task assignment dispute | Trust line → Wiom Ops review | Appeal invariant applies. D&A OS assignment may not be manually overridden. |
| F-04 | General feedback | Trust line | Captured for product and ops learning. No action required. |

### 4.1 Appeals process

```
CSP submits appeal via Trust line
  ↓
Trust line acknowledges and routes to Wiom Ops
  ↓
Wiom Ops reviews the OS computation
  ↓
Outcome A: System computation confirmed correct
  → CSP informed. No change. System state unchanged.

Outcome B: System error identified
  → Correction applied through canonical OS correction event
  → NOT through manual editing of state
  → CSP informed of correction and reason
```

**What Wiom Ops may NOT do in an appeal:**
- Manually change a Quality OS SLA score
- Manually change a Compensation OS entitlement calculation
- Override a D&A OS routing decision
- Reverse an Enforcement OS posture decision

**What Wiom Ops may do:**
- Confirm the system computed correctly
- Identify a data input error that caused incorrect computation
- Initiate a correction event through the appropriate OS channel

---

## §5 Deferred to v2

| Type | Reason for deferral |
|---|---|
| Zone coverage expansion request | Requires Capacity OS workflow + Wiom Ops approval process |
| Territory / zone change request | Complex — requires D&A OS re-allocation and Capacity OS topology change |

---

## §6 Parameters (SPR registration required before build)

| Parameter | Description | Default |
|---|---|---|
| P-RH2-01 | Query response SLA (hours) for self-serve queries | Real-time (0) |
| P-RH2-02 | Trust line acknowledgement SLA for CSP requests (hours) | 2 hours |
| P-RH2-03 | Appeal review SLA (business days) | 3 business days |

---

## §7 Governing Invariants

| ID | Invariant |
|---|---|
| **INV-RH2-01** | CSP_QUERY paths are read-only. No query opens workflow state or creates a platform record. |
| **INV-RH2-02** | Trust line is intake surface only. Trust line does not execute, does not modify system state, does not make discretionary decisions on routing or outcomes. |
| **INV-RH2-03** | Appeal review may only confirm system correctness or identify a system error. Corrections must flow through canonical OS events. No manual override of correct system computation. (P9 — Feedback Without Bargaining) |
| **INV-RH2-04** | R-01 (NetBox pickup) must route through Asset Custody OS v1.4 REQUESTED state. No device may be dispatched without ACS ordering lifecycle. |
| **INV-RH2-05** | Every request produces exactly one routing outcome: ROUTED, REJECTED, or PENDING. ROUTED means the request has been accepted and forwarded to the downstream OS lifecycle — the downstream OS determines final completion. No request is silently ignored. |

---

## §8 Open Items

| OI | Description | Owner |
|---|---|---|
| OI-RH2-01 | Trust line tooling — confirm Trust line has or will have tooling to receive, classify, and route CSP queries and requests. If not, becomes go-live blocker. | Trust line ops lead |
| OI-RH2-02 | F-01/F-02 appeal process — define the exact Wiom Ops review workflow. What does a "review" entail operationally? What OS interfaces does Wiom Ops use to verify computation? | Wiom Ops lead |
| OI-RH2-03 | SPR registration — P-RH2-01, P-RH2-02, P-RH2-03. | SD2 |
| OI-RH2-04 | Q-04 SLA standing visibility — confirm Visibility OS v1.2 governs exactly what a CSP can see. RH-SPEC-02 must not expose more than Visibility OS permits. | SD2 + Visibility OS owner |
| OI-RH2-05 | R-04 withdrawal request — confirm Payment OS v1.5 withdrawal CTA is accessible as an API endpoint that RH-SPEC-02 routes to. | SD2 + Payment OS owner |

---

## §9 Version History

| Version | Date | Status | Changes |
|---|---|---|---|
| **v0.1** | March 15, 2026 | LOCKED | Initial flow spec. 8 CSP_QUERY + 7 CSP_REQUEST + 4 Feedback types. ROUTED/REJECTED/PENDING outcome model. REDIRECTED query outcome added. Trust line intake-only locked. Appeals invariant locked. Device request distinction explicit. |

---

*RH-SPEC-02 — DRAFT — March 15, 2026 — Wiom Internal*
*RH-SPEC-02 — LOCKED — March 15, 2026 — Wiom Internal*
