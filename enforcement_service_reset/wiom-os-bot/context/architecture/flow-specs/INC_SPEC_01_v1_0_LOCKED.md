# INC-SPEC-01 — Platform Incident Reporting Flow Spec v0.1

**Status:** LOCKED
**Date:** March 15, 2026
**Type:** Flow spec — not a full OS. No new state machine. Governance around an existing process.
**Scope:** CSP-reported platform malfunctions — bugs, system errors, API failures — that block CSP execution.
**Trust line role:** Intake surface only — receive, classify, acknowledge, route. Not executor.

---

## §1 Purpose

Platform incident reporting is an existing process that currently flows informally through WhatsApp and field coordinators. INC-SPEC-01 formalises this process into a governed path. This is not a new build — it is governance around what already exists.

**What it governs:** Every CSP-reported platform malfunction gets a governed intake path, a deterministic routing rule, and a governed resolution communication back to the CSP.

**What it does NOT govern:**
- Engineering incident management internals (JIRA, alerting, on-call rotation) — engineering-owned
- Customer complaints — SR OS v1.0
- CSP service requests — RH-SPEC-02
- CL OS state — platform incidents never change connection lifecycle state

**Universal intake rule:** If a CSP reports that the Wiom platform is not working as expected (app crash, API error, scan failure), it routes here. If a CSP reports that a customer's service is not working, it routes to SR OS.

---

## §2 Incident Classification

Incidents are classified at intake. Classification determines routing and SLA.

### 2.1 Incident Types (v1)

| Code | Incident type | Primary executor | Priority |
|---|---|---|---|
| INC-01 | App crash / UI failure | Platform engineering | High |
| INC-02 | API / system error during task execution | Platform engineering | High |
| INC-03 | Device scan / activation failure (platform-side, not device fault) | Platform engineering | High |
| INC-04 | Payment / disbursement system error | Platform engineering + Trust line | Medium |
| INC-05 | Push notification failure | Platform engineering | Medium |
| INC-06 | Task assignment not received | Platform engineering | Medium |

### 2.2 Classification Rule

**INC-03 vs device fault distinction:** If the device hardware is faulty (physical damage, port failure), it routes to RH-SPEC-02 R-03 (NetBox swap). If the QR scan fails due to a platform error (app error code, API timeout), it routes to INC-03.

**INC-04 vs earnings query distinction:** If the CSP cannot access a disbursement they are owed (system error blocking payment), it routes to INC-04. If the CSP wants to understand a calculation, it routes to RH-SPEC-02 Q-01 (earnings query).

---

## §3 Incident Lifecycle States

Every incident record has exactly one state at any time. Engineers must use these states — no additional states may be invented.

| State | Meaning | Terminal? |
|---|---|---|
| **REPORTED** | Incident received and logged. Awaiting Trust line classification and acknowledgement. | No |
| **ACKNOWLEDGED** | Trust line has classified and acknowledged to CSP. Routed to platform engineering. | No |
| **IN_PROGRESS** | Platform engineering is actively investigating. | No |
| **RESOLVED** | Platform engineering has resolved. Trust line has communicated resolution to CSP. | Yes |
| **NOT_A_PLATFORM_ISSUE** | Incident classified as non-platform issue after investigation (e.g., device hardware fault misclassified as INC-03). Record closed. CSP redirected to appropriate channel. | Yes |

**Transition rules:**
- REPORTED → ACKNOWLEDGED: Trust line classifies and sends acknowledgement within P-INC-01
- ACKNOWLEDGED → IN_PROGRESS: Platform engineering accepts the ticket
- IN_PROGRESS → RESOLVED: Engineering confirms fix deployed, Trust line confirms with CSP
- Any state → NOT_A_PLATFORM_ISSUE: If investigation confirms the issue is not a platform bug (e.g., CSP device fault misclassified as INC-03, connectivity issue caused by CSP infrastructure), record closes as NOT_A_PLATFORM_ISSUE. CSP redirected to appropriate channel (RH-SPEC-02 R-03 for device fault). Useful for analytics and misclassification tracking.

---

## §4 Flow

### 3.1 Standard incident flow

```
CSP reports incident
  via CSP App (preferred) or Trust line
  ↓
Trust line: receive, classify, acknowledge
  Acknowledgement SLA: P-INC-01 (default: 2 hours)
  ↓
Trust line routes to platform engineering
  with: incident_type, description, csp_id, affected_task_id (if applicable), timestamp
  ↓
Platform engineering investigates and resolves
  Resolution SLA: P-INC-02 by priority (High: 4h, Medium: 8h)
  ↓
Trust line communicates resolution to CSP
  ↓
Incident record closed
```

### 3.2 CL OS independence rule (locked)

> Platform incident reports do not change CL OS state. CL OS remains the authoritative lifecycle authority. If a bug blocked a CSP installation, the PENDING_INSTALL timer (P74) continues. After the platform fix, the CSP retries the installation action. The incident record and the connection lifecycle record are independent.

This is the most important operational rule. Trust line must not attempt to pause or extend CL OS timers on behalf of a CSP reporting a platform incident. The correct path is: fix the platform, CSP retries.

### 3.3 Installation bug specific flow

```
CSP reports: app crash / scan failure during installation
Classification: INC-01 or INC-03
  ↓
INC-SPEC-01 intake → Trust line acknowledges (P-INC-01)
  ↓
Platform engineering investigates and fixes
  ↓
Trust line: "Platform issue resolved. Please retry the installation."
  ↓
CSP retries installation action
  ↓
CL OS PENDING_INSTALL timer continues throughout — unaffected
```

If CL OS PENDING_INSTALL timer (P74) expires before the fix is deployed, the CL OS transition (PENDING_INSTALL → INSTALLATION_FAILED) occurs as governed. The incident record does not prevent this. Ops may separately decide to create a new connection or extend the window through a governed ops event — but that is a separate action, not part of INC-SPEC-01.

---

## §5 Intake Channels

| Channel | Intake surface | Notes |
|---|---|---|
| CSP App | Dedicated "Report Issue" section | Preferred — structured intake form |
| Trust line (call / chat) | Trust line agent | Unstructured — agent classifies on intake |

**Trust line is intake-only.** Trust line receives, classifies, acknowledges, routes. Trust line does not investigate, fix, or make engineering decisions.

---

## §6 Parameters (SPR registration required before build)

| Parameter | Description | Default |
|---|---|---|
| P-INC-01 | Incident acknowledgement SLA (hours) — Trust line acknowledges to CSP | 2 hours |
| P-INC-02 HIGH | High-priority incident resolution SLA (hours) | 4 hours |
| P-INC-02 MED | Medium-priority incident resolution SLA (hours) | 8 hours |

---

## §7 Governing Invariants

| ID | Invariant |
|---|---|
| **INV-INC-01** | Every CSP-reported platform incident gets an acknowledgement within P-INC-01. No incident is silently ignored. |
| **INV-INC-02** | Platform incidents do not change CL OS state. Connection lifecycle is unaffected by incident reports. |
| **INV-INC-03** | Trust line is intake and communication only. Trust line does not execute fixes, modify system state, or make engineering decisions. |
| **INV-INC-04** | Incident classification is deterministic. An incident that enters as one type does not change classification mid-lifecycle. |
| **INV-INC-05** | Every closed incident produces a resolution communication to the reporting CSP before the record is closed. |

---

## §8 What This Spec Does NOT Define

- **Engineering issue tracker format** — engineering-owned. INC-SPEC-01 governs intake and communication; what happens inside engineering after routing is engineering's domain.
- **Severity escalation within engineering** — engineering-owned.
- **Post-mortem process** — engineering-owned.
- **CSP compensation for platform-caused delays** — not in scope for v1. Would require a separate policy decision and Compensation OS interface.

---

## §9 Open Items

| OI | Description | Owner |
|---|---|---|
| OI-INC-01 | CSP App "Report Issue" form — product and design to define the structured intake form fields. Fields suggested: incident_type (dropdown), description (free text), affected_task_id (optional), screenshot (optional). | Product lead + App design |
| OI-INC-02 | SPR registration — P-INC-01 and P-INC-02 HIGH/MED. | SD2 |
| OI-INC-03 | Trust line tooling — confirm Trust line has or will have a ticketing interface for routing to engineering. If not, OI-INC-03 becomes a go-live blocker. | Trust line ops lead |
| OI-INC-04 | Engineering issue tracker integration — define the handoff format from Trust line to engineering. | SD1 + Trust line |

---

## §10 Version History

| Version | Date | Status | Changes |
|---|---|---|---|
| **v0.1** | March 15, 2026 | LOCKED | Initial flow spec. Six incident types. Lifecycle states: REPORTED/ACKNOWLEDGED/IN_PROGRESS/RESOLVED + NOT_A_PLATFORM_ISSUE terminal. CL OS independence rule. Five invariants. |

---

*INC-SPEC-01 — DRAFT — March 15, 2026 — Wiom Internal*
*INC-SPEC-01 — LOCKED — March 15, 2026 — Wiom Internal*
