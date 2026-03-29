# RH-SPEC-01 — Customer Query & Request Handling Flow Spec v0.1

**Status:** LOCKED
**Date:** March 15, 2026
**Type:** Flow spec — not a full OS. Governs customer-initiated actions that are not complaints.
**Intake surface:** Customer App (primary). No Trust line involvement in v1.
**v1 scope:** Platform-executable only. Requests requiring manual Wiom Ops handling deferred to v2.

---

## §1 Purpose

Every customer-initiated action that is not a complaint and not a recharge must have a governed execution path. Without this, plan changes, account updates, billing queries, and general inquiries fall into WhatsApp or informal ops handling — recreating the human-discretion problem.

**What it governs:** Customer queries (read-only) and customer requests (action-requiring) via the Customer App.

**What it does NOT govern:**
- Customer complaints — SR OS v1.0
- Recharge — CL OS (RECHARGE_VALIDATOR)
- CSP-initiated actions — RH-SPEC-02
- Platform incidents — INC-SPEC-01

**Governing principle:**

> CUSTOMER_QUERY paths are read-only. They never open workflow state. CUSTOMER_REQUEST paths may create state changes. These must be implemented as separate code paths — no shared state machine.

**Service status query rule (locked):**

> CQ-07 is read-only. It returns the current CL OS connection state. If the customer reports that service is not working — loss or degradation — the intake must route to SR OS, not to CQ-07. The query path and the complaint path are mutually exclusive. A service-status query that reveals a degraded state must surface a "Report issue" action that routes directly to SR OS intake.

---

## §2 CUSTOMER_QUERY Domain

Read-only. No workflow state opened. All resolved by platform via Customer App or Ask Wiom. No Trust line involvement.

| Code | Query type | Data source | Cross-OS |
|---|---|---|---|
| CQ-01 | Bill / invoice copy | Payment OS | |
| CQ-02 | Payment receipt | Payment OS | |
| CQ-03 | Outstanding balance | Payment OS | |
| CQ-04 | Recharge history | Payment OS / CL OS | |
| CQ-05 | Plan information | SPR / product catalogue | |
| CQ-06 | Coverage area availability | Capacity OS | |
| CQ-07 | Service / connection status | CL OS via Visibility OS | See §1 service status rule |
| CQ-08 | Active complaint ticket status | SR OS | Read-only — status only, no action |

### 2.1 Query resolution rule

Every query produces one of:

- **RESOLVED** — data returned to customer
- **UNAVAILABLE** — data cannot be retrieved (system error) — error message displayed, retry available
- **REDIRECTED** — query reveals a complaint situation → customer prompted to file SR OS complaint

Queries never create tasks, never open complaint records, never trigger OS state changes.

---

## §3 CUSTOMER_REQUEST Domain

Action-required. May create platform state changes. All executed by platform in v1. All requests produce a governed outcome: FULFILLED, REJECTED, or PENDING (where async processing is required).

| Code | Request type | Executor | Cross-OS interface | v1 scope |
|---|---|---|---|---|
| CR-01 | Name update | Platform | Account record | Yes |
| CR-02 | Phone number update | Platform | Account record + OTP verification | Yes |
| CR-03 | Email update | Platform | Account record + verification | Yes |
| CR-04 | Plan change | Platform | CL OS eligibility check | Yes |
| CR-05 | Auto-recharge setup / change | Platform | Payment OS | Yes |
| CR-06 | Payment method update | Platform | Payment OS | Yes |
| CR-07 | Service cancellation (voluntary exit) | Platform | Exit OS v1.6 | Yes |

### 3.1 Request lifecycle

```
Customer initiates request via Customer App
  ↓
Platform validates request
  (eligibility check, OTP if required, OS interface check)
  ↓
FULFILLED → confirmation shown to customer
REJECTED  → reason shown, retry available if applicable
PENDING   → "In progress" shown, customer notified on completion

PENDING must transition to FULFILLED or REJECTED before P-RH1-02 timeout. If timeout expires without resolution, the request transitions to REJECTED with reason = PROCESSING_TIMEOUT and the customer is notified.
```

### 3.2 Request outcomes

| Outcome | Meaning | Customer experience |
|---|---|---|
| FULFILLED | Request completed successfully | Confirmation + updated state visible |
| REJECTED | Request cannot be fulfilled | Clear reason + next step (e.g., "Plan change not available during current recharge period") |
| PENDING | Request accepted, processing async | Progress indicator + notification on completion |

---

## §4 Deferred to v2

These request types are **not in scope for v1** due to complexity:

| Type | Reason for deferral |
|---|---|
| Service shifting (same zone) | Requires CL OS + D&A OS re-allocation + CSP physical work coordination |
| Service shifting (cross-zone) | Requires D&A OS re-allocation in new zone + Capacity OS check |
| Billing dispute / refund | Requires Wiom Ops manual review — not platform-executable |
| Device swap request (customer-side) | Asset Custody OS + logistics + field execution |
| Device return request (customer-side) | Asset Custody OS + logistics coordination |
| Account deletion | Exit OS coordination required — treat as service cancellation for v1 |

---

## §5 Parameters (SPR registration required before build)

| Parameter | Description | Default |
|---|---|---|
| P-RH1-01 | OTP validity window for account updates (minutes) | 10 minutes |
| P-RH1-02 | Request pending timeout — maximum time before PENDING request resolves or fails (hours) | 24 hours |

---

## §6 Governing Invariants

| ID | Invariant |
|---|---|
| **INV-RH1-01** | CUSTOMER_QUERY paths are read-only. No query opens workflow state or creates a platform record. |
| **INV-RH1-02** | A service-status query (CQ-07) that returns a degraded or inactive connection state must surface a "Report issue" action routing to SR OS. The query does not create a complaint record — only the customer's choice to report does. |
| **INV-RH1-03** | Every CUSTOMER_REQUEST produces exactly one outcome: FULFILLED, REJECTED, or PENDING. No request is silently ignored. |
| **INV-RH1-04** | Trust line is not the intake layer for customer requests in v1. All customer requests are handled via Customer App. If a customer contacts Trust line with a request, Trust line directs them to the Customer App. |
| **INV-RH1-05** | Service cancellation (CR-07) routes to Exit OS v1.6. RH-SPEC-01 does not govern the exit lifecycle — it only handles the intake routing. |

---

## §7 Open Items

| OI | Description | Owner |
|---|---|---|
| OI-RH1-01 | CR-04 (plan change) eligibility check — define when plan changes are allowed vs blocked. E.g., during active recharge period? During pending installation? | Product lead |
| OI-RH1-02 | CR-07 (service cancellation) — confirm the exact Exit OS v1.6 entry point. Which Exit OS state does customer-initiated cancellation enter? | SD2 + Exit OS owner |
| OI-RH1-03 | SPR registration — P-RH1-01 and P-RH1-02. | SD2 |
| OI-RH1-04 | CQ-07 service status rule — "Report issue" action design. Customer App must surface SR OS intake directly from the status screen. Design and product to define the UX flow. | Product lead + App design |
| OI-RH1-05 | Ask Wiom integration — CQ-05 (plan information) and CQ-06 (coverage query) can be handled by Ask Wiom chat. Define handoff between structured query and conversational interface. | Product lead |

---

## §8 Version History

| Version | Date | Status | Changes |
|---|---|---|---|
| **v0.1** | March 15, 2026 | LOCKED | Initial flow spec. 8 CUSTOMER_QUERY types. 7 CUSTOMER_REQUEST types. Service status rule locked. Trust line exclusion locked. PENDING → terminal timeout rule added. 5 invariants. |

---

*RH-SPEC-01 — DRAFT — March 15, 2026 — Wiom Internal*
*RH-SPEC-01 — LOCKED — March 15, 2026 — Wiom Internal*
