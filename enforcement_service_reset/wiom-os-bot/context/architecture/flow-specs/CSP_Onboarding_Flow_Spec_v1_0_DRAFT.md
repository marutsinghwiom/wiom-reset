# CSP Onboarding Flow Spec v1.0 — Including Re-Entry Gate

**Status:** LOCKED (defaults applied — pending founder confirmation of T_COOLOFF, OI-ONB-04)
**Date:** March 19, 2026
**Type:** Flow spec — governs CSP onboarding and re-entry after exit
**Source:** BDN-EX-02 (SC-EX-10)
**Service:** Onboarding Service (ONB) — registered in RA v2.7 as 15th service
**Coupled with:** Exit OS v1.7 (S6 metadata), Exclusion Policy v1.0

---

## §1 Purpose

Every CSP entering the Wiom network — whether first-time or returning after exit — must pass through a governed onboarding flow. Without this, the system has no mechanism to:
1. Prevent integrity-banned CSPs from re-entering
2. Enforce cooling-off periods after exit
3. Link returning CSPs to their prior exit history
4. Ensure deterministic re-entry decisions (no human judgment)

**What it governs:** CSP application evaluation, eligibility determination, re-entry gate for previously exited CSPs.

**What it does NOT govern:**
- Exit lifecycle — Exit OS v1.6+
- Enforcement posture — Enforcement OS
- Device allocation — Asset Custody OS
- Zone assignment — Capacity OS + D&A OS (post-onboarding)

---

## §2 Onboarding Channels

| Channel | Type | Description |
|---|---|---|
| First-time onboarding | Standard | New CSP with no prior Wiom history |
| Re-entry after exit | Governed | Previously exited CSP applying to rejoin |

Both channels converge at the same eligibility evaluation. Re-entry adds additional checks (§4).

---

## §3 First-Time Onboarding Flow

```
CSP submits application
  ↓
Identity verification (KYC/PAN/phone/bank)
  ↓
Zone eligibility check (Capacity OS — zone has capacity?)
  ↓
Background check (no integrity flags from external sources)
  ↓
APPROVED → CSP onboarded → D&A OS initial allocation
  or
DENIED → reason provided → reapplication permitted after correction
```

### 3.1 First-Time Eligibility Criteria

| Criterion | Source | Blocking? |
|---|---|---|
| Valid KYC documentation | Identity verification | Yes |
| Valid bank account | Payment OS prerequisite | Yes |
| Zone with available capacity | Capacity OS P65 (initial cap) | Yes |
| No external integrity flags | Background check | Yes |
| Agrees to platform terms | Legal/compliance | Yes |

---

## §4 Re-Entry Gate (BDN-EX-02)

### 4.1 Core Principles

1. **No resurrection.** Re-entry is a fresh start. No restoration of prior state, tenure, privileges, stock, devices, or financial history.
2. **Deterministic.** Rules over exit metadata. No human judgment. No "case-by-case" evaluation.
3. **Identity linkage.** System matches returning applicants to prior exit records using KYC/PAN/phone/device/bank identifiers.

### 4.2 Re-Entry Decision Flow

```
CSP submits re-entry application
  ↓
Identity resolution — match against prior exit records
  ↓
IF no prior exit found → treat as first-time (§3)
  ↓
IF prior exit found:
  ↓
  Check 1: Integrity ban?
    exit_type = B2 OR integrity_flag = true → DENIED (unless explicit override)
  ↓
  Check 2: Cooling-off period?
    S6_timestamp + T_COOLOFF > now → DENIED (cooling-off active)
  ↓
  Check 3: Standard eligibility (same as §3.1)?
    Any criterion failed → DENIED
  ↓
  ALL CHECKS PASS → APPROVED
  ↓
  Emit CSP_REENTRY_EVALUATED + CSP_REENTRY_APPROVED
  ↓
  Fresh onboarding: new csp_id, new allocation, new devices
```

### 4.3 Exit Metadata Consumed (from Exit OS S6)

Re-entry evaluation requires the following metadata from the prior exit record:

| Field | Type | Required | Description |
|---|---|---|---|
| exit_type | Enum: VOLUNTARY / B1 / B2 | Yes | How exit occurred |
| risk_state_at_exit | String | Yes | Enforcement posture at exit time |
| exit_reason_code | String | Yes | Machine-readable exit reason |
| integrity_flag | Boolean | Yes | True if any FPV confirmed during tenure |
| fpv_types[] | Array[String] | Yes | FPV type codes from EVS. Empty if none. |
| exit_timestamp | ISO-8601 UTC | Yes | When S6 completed |

### 4.4 Re-Entry Rules

| Rule | Condition | Result |
|---|---|---|
| **R1 — Integrity ban** | exit_type = B2 OR integrity_flag = true | DENIED. No re-entry. Permanent unless explicit governance override. |
| **R2 — Cooling-off** | exit_type != B2 AND integrity_flag = false AND (now - exit_timestamp) < T_COOLOFF | DENIED. Cooling-off active. CSP may reapply after T_COOLOFF expires. |
| **R3 — Standard eligibility** | Cooling-off expired + all §3.1 criteria met | APPROVED. Fresh onboarding begins. |
| **R4 — Governance override** | R1 denied + explicit governance decision to permit | APPROVED with override_ref. Requires documented justification. Audit trail mandatory. |

### 4.5 Identity Resolution

The system must detect returning applicants even if they use different contact details. Matching uses multiple identifiers:

| Identifier | Match Type | Confidence |
|---|---|---|
| PAN number | Exact | High — unique per individual |
| KYC document number | Exact | High |
| Phone number | Exact | Medium — can change |
| Bank account | Exact | Medium — can change |
| Device IMEI (if prior devices) | Exact | Medium |
| Name + address | Fuzzy | Low — used only for flagging |

**Match threshold:** Any single High-confidence match → prior exit record linked. Two Medium matches → linked. Low-confidence matches flag for review but do not auto-link.

---

## §5 Events

| Event | Emitter | Class | Trigger |
|---|---|---|---|
| CSP_REENTRY_EVALUATED | ONB | FACT | Re-entry application processed |
| CSP_REENTRY_APPROVED | ONB | FACT | All checks passed |
| CSP_REENTRY_DENIED | ONB | FACT | Any check failed |

All registered in ESR v2.7 and RA v2.7.

---

## §6 Parameters

| Parameter | SPR ID | Description | Default | Tier |
|---|---|---|---|---|
| T_COOLOFF | P133 | Cooling-off period (days) from S6 | 90 days (default) | Calibration |

---

## §7 Governing Invariants

| ID | Invariant |
|---|---|
| **INV-ONB-01** | Re-entry is a fresh start. No prior state, tenure, stock, or privileges carry over. |
| **INV-ONB-02** | Integrity-banned CSPs (B2 exit or integrity_flag=true) are denied re-entry unless explicit governance override with audit trail. |
| **INV-ONB-03** | Re-entry decisions are deterministic. Same exit metadata + same current state = same decision. No human judgment in evaluation. |
| **INV-ONB-04** | Identity resolution must link returning applicants to prior exit records. Failure to detect a returning applicant is a system defect, not a valid bypass. |
| **INV-ONB-05** | Cooling-off period is absolute. No early re-entry for non-integrity exits. |
| **INV-ONB-06** | Every re-entry evaluation emits exactly one of CSP_REENTRY_APPROVED or CSP_REENTRY_DENIED. No silent processing. |

---

## §8 Exclusion Policy (Integrity Ban Rules)

### 8.1 Permanent Exclusion Criteria

A CSP is permanently excluded from re-entry if ANY of the following are true:

| Criterion | Source | Override? |
|---|---|---|
| exit_type = B2 (integrity exit) | Exit OS S6 metadata | Only via R4 governance override |
| integrity_flag = true | Exit OS S6 metadata | Only via R4 governance override |
| FPV-01 (credential fraud) confirmed | EVS record | No override in v1 |
| FPV-03 (recharge fraud) confirmed | EVS record | No override in v1 |
| FPV-07 (identity fraud) confirmed | EVS record | No override in v1 |

### 8.2 Temporary Exclusion (Cooling-Off)

All non-integrity exits (VOLUNTARY, B1 performance) are subject to T_COOLOFF from S6 completion. During cooling-off, re-entry applications are denied with reason = COOLOFF_ACTIVE and the remaining days provided.

### 8.3 Governance Override Protocol

R4 overrides are exceptional. Requirements:
1. Documented justification referencing specific circumstances
2. Dual approval (founder + one other governance stakeholder)
3. override_ref recorded in CSP_REENTRY_APPROVED payload
4. Audit trail immutable per P85

---

## §9 Open Items

| OI | Description | Owner | Blocking? |
|---|---|---|---|
| OI-ONB-01 | T_COOLOFF default value. Suggest 90-180 days. | Satyam | Yes |
| OI-ONB-02 | Identity resolution implementation. PAN/KYC matching infra. | Engineering | No — can be build-time |
| OI-ONB-03 | Fuzzy name+address matching threshold. | Product | No |
| OI-ONB-04 | FPV-01/03/07 "no override" rule — confirm permanent for v1. | Satyam | Yes |

---

## §10 Version History

| Version | Date | Status | Changes |
|---|---|---|---|
| v1.0 | March 19, 2026 | DRAFT | Initial. First-time + re-entry flows. 4 re-entry rules. Identity resolution. Exclusion policy. 6 invariants. 3 events. 1 parameter. Source: BDN-EX-02. |

---

*CSP Onboarding Flow Spec v1.0 — DRAFT — March 19, 2026 — Wiom Internal*
