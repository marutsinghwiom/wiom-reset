# Architecture Note — Request Handling & CSP Issue Governance v0.3

**Date:** March 15, 2026
**Status:** LOCKED — incorporates consultant review rounds 1, 2, and 3. Architecture decisions locked. Spec drafting may begin.
**Supersedes:** Architecture_Note_RH_Specs_v0_2.md
**Version:** v0.4

---

## 1. Final Architecture — Four-Way Split (LOCKED)

**Universal intake classification rule (locked):**

| Input type | Classification | Handler | Workflow state opened? |
|---|---|---|---|
| Service problem — loss, degradation, defect | Complaint | SR OS | Yes — complaint record |
| Read-only information request | Query | RH-SPEC-01 (customer) / RH-SPEC-02 (CSP) | Never |
| Action request — state change or execution | Request | RH-SPEC-01 (customer) / RH-SPEC-02 (CSP) | Yes — request record |
| Platform malfunction report | Incident | INC-SPEC-01 | Yes — incident record |

This rule is applied at every intake surface — Customer App, CSP App, Trust line, and any future channel.

```
Customer or CSP input
          ↓
Is it a service problem (loss, degradation, defect)?
  YES → Complaint → SR OS v1.0 (LOCKED)
  NO  ↓
Is it a customer-initiated action?
  ↓
  Read-only? → CUSTOMER_QUERY → RH-SPEC-01
  Action?    → CUSTOMER_REQUEST → RH-SPEC-01
Is it CSP-initiated?
  ↓
  Read-only? → CSP_QUERY → RH-SPEC-02
  Action?    → CSP_REQUEST → RH-SPEC-02
  Feedback?  → RH-SPEC-02
Is it a platform malfunction report?
  YES → INC-SPEC-01
CSP discovers customer service issue?
  → SR OS FIELD intake (already covered in SR OS §2.4)
```

| Spec | Governs | Subdomains | Initiator | Trust line? |
|---|---|---|---|---|
| **SR OS v1.0** | Customer service complaints | — | Customer | No |
| **RH-SPEC-01** | Customer queries & requests | CUSTOMER_QUERY / CUSTOMER_REQUEST | Customer | No — platform only |
| **RH-SPEC-02** | CSP queries & requests | CSP_QUERY / CSP_REQUEST / Feedback | CSP | Yes — intake only |
| **INC-SPEC-01** | Platform incident reporting | Incident types | CSP | Yes — intake only |

**Governing principle:**

> SR OS must remain pure service-resolution truth. Query flows must never open workflow state. Request flows must never contaminate SLA measurement. Platform incidents must not enter the request workflow. Each spec governs exactly one class of initiator-action pair.

---

## 2. RH-SPEC-01 — Customer Query & Request Handling

**Renamed from "Customer Request Handling" to reflect both subdomains.**

**v1 scope:** Platform-executable only. Customer App is the primary interface. Trust line is not the intake layer for customer-side flows in v1.

**Structural rule:** CUSTOMER_QUERY paths are read-only and never open workflow state. CUSTOMER_REQUEST paths may create state changes. These must be implemented as separate code paths — no shared state machine.

### CUSTOMER_QUERY (v1)

Read-only. No workflow state opened. Platform-resolved via Customer App or Ask Wiom.

| # | Query type | Data source |
|---|---|---|
| CQ-01 | Bill / invoice copy | Payment OS |
| CQ-02 | Payment receipt | Payment OS |
| CQ-03 | Outstanding balance | Payment OS |
| CQ-04 | Recharge history | Payment OS / CL OS |
| CQ-05 | Plan information | SPR / product catalogue |
| CQ-06 | Coverage area availability | Capacity OS |
| CQ-07 | Service / connection status | CL OS via Visibility OS |
| CQ-08 | Active complaint ticket status | SR OS |

**Service status query rule (locked):**

> CQ-07 is read-only. It returns the current CL OS connection state. It does not create a complaint record. If the customer is reporting that service is not working — loss or degradation — the intake must route to SR OS, not to CQ-07. The query path and the complaint intake path are mutually exclusive.
>
> **Operational rule:** If a service-status query detects a degraded or inactive connection state, the Customer App must surface a "Report issue" action that routes directly to SR OS intake. Without this, customers will keep refreshing status without raising a complaint, and service-resolution truth is never captured.

### CUSTOMER_REQUEST (v1)

Action-required. May create platform state changes. Platform-executed.

| # | Request type | Executor | Cross-OS |
|---|---|---|---|
| CR-01 | Name update | Platform | Account record |
| CR-02 | Phone number update | Platform | Account record + OTP |
| CR-03 | Email update | Platform | Account record |
| CR-04 | Plan change | Platform | CL OS eligibility check |
| CR-05 | Auto-recharge setup / change | Platform | Payment OS |
| CR-06 | Payment method update | Platform | Payment OS |
| CR-07 | Service cancellation (voluntary exit) | Platform | Exit OS v1.6 |

### Deferred to v2

- Service shifting (R-SVC-04/05) — CL OS + D&A OS + Capacity OS coordination
- Billing dispute / refund — requires Wiom Ops manual review
- Device swap / return — Asset Custody OS + logistics + field execution
- Account deletion — Exit OS coordination required

**Why device requests are deferred:** Device swap and return touch Asset Custody OS, potentially CL OS, logistics, and field execution. That is materially more complex than platform-executable requests. If a customer reports a device fault in v1, it routes to SR OS as a service complaint — that path is already governed.

### One-line definition

> RH-SPEC-01 governs all customer-initiated actions that are not complaints — read-only queries via CUSTOMER_QUERY and state-changing actions via CUSTOMER_REQUEST — with platform as the executor and Customer App as the primary interface.

---

## 3. RH-SPEC-02 — CSP Query & Request Handling

**Trust line role:** Intake surface only — receive, classify, acknowledge, route. Trust line does not execute. System routes execution to platform, Wiom Ops, or engineering. Trust line must not become a discretionary executor or shadow operations team.

### CSP_QUERY (v1)

Read-only. No workflow state opened. Platform-resolved. Trust line handles queries that cannot be self-served via CSP App.

| # | Query type | Data source |
|---|---|---|
| Q-01 | Earnings balance | Compensation OS |
| Q-02 | Settlement status | Payment OS |
| Q-03 | Deposit balance | Payment OS |
| Q-04 | SLA standing | Quality OS via Visibility OS |
| Q-05 | Task history | Task engine |
| Q-06 | Connection stock | CL OS / D&A OS |
| Q-07 | Enforcement posture | Enforcement OS via Visibility OS |
| Q-08 | Deduction explanation | Compensation OS + Payment OS |

### CSP_REQUEST (v1)

Action-required. May create workflow state. Executor varies.

**Device request distinction:** Customer-side device workflows (swap, return) are deferred to v2 because they require field execution coordination between customer premises and Wiom logistics. CSP-side device requests are included in v1 because the CSP is already the operational executor — they are initiating and executing the same physical action.

| # | Request type | Executor |
|---|---|---|
| R-01 | NetBox pickup (new device) | Asset Custody OS v1.4 + Wiom Ops dispatch |
| R-02 | NetBox return | Asset Custody OS RETURN states |
| R-03 | NetBox swap (faulty device) | Wiom Ops + Asset Custody OS |
| R-04 | Withdrawal request | Payment OS v1.5 withdrawal CTA |
| R-05 | Technician delegation setup | CSP App platform |
| R-06 | CSP profile update | Platform |
| R-07 | Training / support resource request | Trust line receives and routes to Wiom Ops training queue. Trust line is intake only — Wiom Ops is executor. |

### Feedback & Appeals (v1)

| # | Type | Executor |
|---|---|---|
| F-01 | Earnings / deduction dispute | Trust line → Wiom Ops |
| F-02 | SLA measurement appeal | Trust line → Wiom Ops |
| F-03 | Task assignment dispute | Trust line → Wiom Ops |
| F-04 | General feedback | Trust line |

**Governing invariant (locked):**

> Appeal review may only confirm system correctness or identify a system error. If a system error is confirmed, the correction is applied through a canonical OS correction event — not through manual editing. Appeal review may never override a correct system computation. P9 (Feedback Without Bargaining) governs the spirit. This invariant governs the mechanics.

### Deferred to v2

- Zone coverage expansion (Capacity OS + Wiom Ops workflow)
- Large infrastructure / territory requests

### One-line definition

> RH-SPEC-02 governs all CSP-initiated flows that are not execution tasks — read-only queries via CSP_QUERY and action-requiring flows via CSP_REQUEST and Feedback — with Trust line as intake surface only.

---

## 4. INC-SPEC-01 — Platform Incident Reporting

**v1 scope:** Existing capture process being formalised. Not a new build — governance around what already exists.

**Why separate from RH-SPEC-02:**

| | Request | Incident |
|---|---|---|
| User action | Ask system to do something | Report system malfunction |
| Lifecycle | accept → execute → complete | acknowledge → investigate → fix |
| Executor | Platform / CSP / Ops | Platform engineering |
| Output | Fulfilled request | System fix |
| Opens CSP task? | Sometimes | Never |

**Trust line role:** Intake and communication. Trust line acknowledges, classifies, routes to platform engineering, communicates resolution back to CSP.

### Incident Types (v1)

| # | Type | Executor |
|---|---|---|
| INC-01 | App crash / UI failure | Platform engineering |
| INC-02 | API / system error during task | Platform engineering |
| INC-03 | Device scan / activation failure (platform-side) | Platform engineering |
| INC-04 | Payment / disbursement system error | Platform engineering + Trust line |
| INC-05 | Push notification failure | Platform engineering |
| INC-06 | Task assignment not received | Platform engineering |

**Key architectural invariant (locked):**

> Platform incident reports do not change CL OS state. CL OS remains the authoritative lifecycle authority. If a bug blocked a CSP installation, the PENDING_INSTALL timer (P74) continues. After the platform fix, the CSP retries. The incident record and the connection lifecycle record are independent.

**Installation bug flow (definitive):**

```
CSP reports bug → INC-SPEC-01 intake → Trust line acknowledges
→ Platform engineering investigates and fixes
→ Trust line communicates resolution to CSP
→ CSP retries installation action
→ CL OS PENDING_INSTALL timer continues throughout — unaffected
```

### One-line definition

> INC-SPEC-01 governs the intake, routing, and resolution communication of CSP-reported platform malfunctions, with Trust line as intake surface and platform engineering as the sole executor.

---

## 5. All Locked Decisions

| Decision | Resolution |
|---|---|
| Architecture split | Four-way: SR OS / RH-SPEC-01 / RH-SPEC-02 / INC-SPEC-01 |
| Query vs request | Separate subdomains in both RH-SPEC-01 and RH-SPEC-02. Queries never open workflow state. |
| RH-SPEC-01 naming | "Customer Query & Request Handling" — not just requests |
| Device requests v1 | Deferred — Asset Custody + logistics complexity |
| Service status query rule | Read-only. Reports of actual service loss route to SR OS — mutually exclusive paths. |
| Trust line scope | CSP-side only (RH-SPEC-02 + INC-SPEC-01). Not involved in RH-SPEC-01 v1. |
| Appeals invariant | Correction via OS event only — never manual override of correct computation |
| INC-SPEC-01 v1 | Yes — existing process being governed |
| RH-SPEC-01 v1 | CUSTOMER_QUERY + CUSTOMER_REQUEST. Platform-executable only. |
| RH-SPEC-02 v1 | CSP_QUERY + CSP_REQUEST + Feedback. Coverage expansion deferred. |

---

## 6. Build Order

```
1. AC-AMT-01      Asset Custody OS v1.4 — self-contained, clears B3 build dependency
2. INC-SPEC-01    Platform incident reporting — precedes RH specs because it governs an
                  existing process and introduces no new workflow engine dependencies
3. RH-SPEC-01     Customer queries & requests — platform-executable, bounded scope
4. RH-SPEC-02     CSP queries & requests — heavier (queries + requests + appeals)
5. Build blockers SRS and CIS build spec dry runs
```

---

*Architecture Note v0.4 — Request Handling & CSP Issue Governance — LOCKED — March 15, 2026 — Wiom Internal*
*Three consultant review rounds complete. All decisions locked. Spec drafting may begin.*
