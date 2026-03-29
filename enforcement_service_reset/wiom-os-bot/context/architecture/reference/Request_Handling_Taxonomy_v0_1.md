# Request Handling — Taxonomy v0.1

**Date:** March 15, 2026
**Purpose:** Comprehensive first-principles enumeration of all request types for RH-SPEC-01.
**Method:** Derived from actor touchpoints (Customer × CSP × Platform), lifecycle phases, and Wiom governance model.
**Status:** DRAFT — pending founder review and scope decisions before RH-SPEC-01 drafting begins.

---

## Governing principle

A **request** is any initiated action that:
- Requires a governed response
- Does NOT generate service-resolution truth (those are complaints → SR OS)
- Has a deterministic executor and execution path
- Produces a governed outcome (fulfilled, rejected, or redirected)

Requests differ from complaints in one structural way: a complaint describes something broken. A request describes something wanted.

---

## Taxonomy Structure

Each request has four attributes locked at classification:

| Attribute | Options |
|---|---|
| **Initiator** | Customer / CSP / System (auto-triggered) |
| **Executor** | Platform (automated) / Wiom Ops / CSP / Hybrid |
| **Execution domain** | Account / Service / Device / Commercial / Informational |
| **SLA signal to Quality OS?** | No (requests never generate service-resolution truth) |

---

## Domain 1 — Account & Identity Requests (Customer-initiated)

Requests related to the customer's account record. Platform-executable for most.

| # | Request type | Initiator | Executor | Notes |
|---|---|---|---|---|
| R-ACC-01 | Name update | Customer | Platform | Update customer name on record |
| R-ACC-02 | Address update (non-service-affecting) | Customer | Platform | Billing address only — no connection relocation |
| R-ACC-03 | Mobile number update | Customer | Platform | OTP verification required |
| R-ACC-04 | Email update | Customer | Platform | Verification required |
| R-ACC-05 | Account deletion / deregistration | Customer | Platform + Wiom Ops | Triggers exit flow if active connections exist |
| R-ACC-06 | Duplicate account merge | Customer | Wiom Ops | Manual review required |
| R-ACC-07 | Account reactivation (post-voluntary pause) | Customer | Platform | |

---

## Domain 2 — Service Configuration Requests (Customer-initiated)

Requests that change how a service is configured, without relocating or terminating it.

| # | Request type | Initiator | Executor | Notes |
|---|---|---|---|---|
| R-SVC-01 | Plan change (upgrade / downgrade) | Customer | Platform | Pricing authority is system-defined (P3). Customer selects from available plans only. |
| R-SVC-02 | Recharge reminder setup / change | Customer | Platform | Notification preference only |
| R-SVC-03 | Auto-recharge setup | Customer | Platform | Payment method binding |
| R-SVC-04 | Service shifting (same zone) | Customer | CSP + Platform | Connection relocation — CSP executes physical work, platform updates record |
| R-SVC-05 | Service shifting (cross-zone) | Customer | Wiom Ops + CSP | Requires D&A OS re-allocation in new zone |
| R-SVC-06 | Temporary service hold request | Customer | Platform | Distinct from system-triggered PAUSED. Customer-requested hold if product supports it. |
| R-SVC-07 | Service cancellation (voluntary exit) | Customer | Platform | Enters Exit OS v1.6 lifecycle |
| R-SVC-08 | Second connection request (same premises) | Customer | Platform + D&A OS | New connection object created via CL OS |

---

## Domain 3 — Billing & Payment Requests (Customer-initiated)

Requests related to financial records, receipts, and payment methods. Informational or platform-executable. Never CSP-executed.

| # | Request type | Initiator | Executor | Notes |
|---|---|---|---|---|
| R-BIL-01 | Bill / invoice copy request | Customer | Platform | System-generated document retrieval |
| R-BIL-02 | Payment receipt request | Customer | Platform | Transaction record retrieval |
| R-BIL-03 | Billing dispute / query | Customer | Wiom Ops | Informational — ops reviews and responds. Does not create CSP task. |
| R-BIL-04 | Refund request | Customer | Wiom Ops | Manual review + approval required |
| R-BIL-05 | Payment method update | Customer | Platform | Card / UPI / bank account change |
| R-BIL-06 | Payment failure investigation | Customer | Platform + Wiom Ops | Platform checks first; escalates to ops if unresolved |
| R-BIL-07 | Tax invoice request (GST) | Customer | Platform | Auto-generated on request |
| R-BIL-08 | Outstanding balance query | Customer | Platform | Read-only |
| R-BIL-09 | Carry-fee dispute (CSP device custody) | Customer | Wiom Ops | Ops reviews carry-fee record — no CSP task |

---

## Domain 4 — Device / NetBox Requests (Customer-initiated)

Requests about the Wiom-owned device at customer premises.

| # | Request type | Initiator | Executor | Notes |
|---|---|---|---|---|
| R-DEV-01 | Device swap / replacement request | Customer | CSP + Platform | Faulty device — CSP retrieves and delivers replacement. Asset Custody OS governs device lifecycle. |
| R-DEV-02 | Device return request (post-cancellation) | Customer | CSP | Asset Custody OS RETURN states govern |
| R-DEV-03 | Device relocation (within premises) | Customer | CSP | Physical work — may affect signal quality |
| R-DEV-04 | Device query (serial number, model) | Customer | Platform | Informational — read from custody record |

---

## Domain 5 — General Inquiry Requests (Customer-initiated)

Pure informational requests. Platform-answered via Ask Wiom or FAQ. Never create CSP tasks.

| # | Request type | Initiator | Executor | Notes |
|---|---|---|---|---|
| R-INQ-01 | Plan information query | Customer | Platform | Available plans, pricing, features |
| R-INQ-02 | Coverage area query | Customer | Platform | Zone availability lookup |
| R-INQ-03 | Recharge history query | Customer | Platform | Transaction log |
| R-INQ-04 | Service status query | Customer | Platform | Current connection state |
| R-INQ-05 | CSP contact query | Customer | Platform | CSP name — not direct contact details (P2) |
| R-INQ-06 | Referral / offers query | Customer | Platform | If referral programme exists |
| R-INQ-07 | Network speed / plan specifications query | Customer | Platform | |
| R-INQ-08 | Fair usage policy query | Customer | Platform | |

---

## Domain 6 — CSP-initiated Service Requests

Requests initiated by the CSP about connections, devices, or operations under their scope.

| # | Request type | Initiator | Executor | Notes |
|---|---|---|---|---|
| R-CSP-01 | NetBox pickup request (new device) | CSP | Wiom Ops + Asset Custody OS | CSP requests additional devices. Capacity OS cap check governs approval. Asset Custody OS v1.4 amendment covers ordering pre-states. |
| R-CSP-02 | NetBox return request (device exit) | CSP | Asset Custody OS | RETURN state in Asset Custody OS |
| R-CSP-03 | NetBox swap request (faulty device) | CSP | Wiom Ops | CSP reports device fault — ops arranges replacement |
| R-CSP-04 | Earnings / settlement query | CSP | Platform | Read from Compensation OS / Payment OS |
| R-CSP-05 | Deposit balance query | CSP | Platform | Read from Payment OS deposit record |
| R-CSP-06 | Withdrawal request | CSP | Payment OS | Governed by Payment OS v1.5 withdrawal CTA |
| R-CSP-07 | CSP profile update (contact details) | CSP | Platform | Phone, address |
| R-CSP-08 | Technician delegation setup | CSP | Platform | Delegation layer in CSP App |
| R-CSP-09 | Task dispute / appeal | CSP | Wiom Ops | CSP disputes task assignment or SLA measurement — ops reviews. Does not reverse Quality OS signal. |
| R-CSP-10 | CSP exit request (voluntary) | CSP | Exit OS v1.6 | Enters Exit OS lifecycle — not a request flow |
| R-CSP-11 | Zone coverage expansion request | CSP | Wiom Ops + Capacity OS | CSP requests to serve a new zone — capacity check required |
| R-CSP-12 | Training / support resource request | CSP | Wiom Ops | Outside intervention window — informal capability support |

---

## Domain 7 — System-triggered Administrative Requests

Requests auto-generated by the system that require governed handling — not initiated by customer or CSP.

| # | Request type | Initiator | Executor | Notes |
|---|---|---|---|---|
| R-SYS-01 | KYC verification request | System | Platform + Customer | Identity verification at account creation or periodic review |
| R-SYS-02 | Payment mandate refresh | System | Platform + Customer | Auto-recharge mandate expiry |
| R-SYS-03 | Device audit request | System | CSP | Periodic device condition check — Asset Custody OS |
| R-SYS-04 | Compliance documentation request | System | CSP + Wiom Ops | Regulatory or legal requirement |

---

## Extensibility Provisions

The taxonomy is structured for ongoing extension. Three provisions:

### Provision 1 — Domain extension
New request domains can be added by creating a new R-{DOMAIN}-xx prefix. No OS amendment required — domain taxonomy lives in the Request Handling flow spec.

### Provision 2 — Request type addition within domain
New request types within an existing domain require a flow spec update with product sign-off. No OS amendment required unless the new type requires a new cross-OS contract (e.g., a new type that requires a CL OS state check).

### Provision 3 — Executor re-assignment
If an executor changes for an existing type (e.g., a manual Wiom Ops step becomes platform-automated), this is a flow spec update. No OS amendment unless the cross-OS interface changes.

---

## Scope Decision Required (Founder)

Before RH-SPEC-01 is drafted, these decisions are needed:

| Decision | Options |
|---|---|
| Which domains are in scope for v1? | All 7 / subset — informational and account requests are low-cost to include; device and CSP requests have more complexity |
| Platform vs Wiom Ops boundary | What does "Wiom Ops" mean operationally in v1? Is there an admin interface? |
| R-SVC-04/05 (service shifting) | Is this in scope for v1? Requires D&A OS re-allocation — significant complexity |
| R-BIL-03/04 (billing dispute / refund) | Manual review flow — requires ops tooling |
| R-CSP-09 (task dispute) | Policy decision — can a CSP appeal a Quality OS signal? |

---

## Count Summary

| Domain | Request types | Primary executor |
|---|---|---|
| Account & Identity | 7 | Platform |
| Service Configuration | 8 | Mixed |
| Billing & Payment | 9 | Platform / Ops |
| Device / NetBox | 4 | CSP / Platform |
| General Inquiry | 8 | Platform |
| CSP-initiated | 12 | Mixed |
| System-triggered | 4 | Mixed |
| **Total** | **52** | — |

---

*Request Handling Taxonomy v0.1 — March 15, 2026 — Wiom Internal*
*Pending founder scope decisions before RH-SPEC-01 drafting begins.*
