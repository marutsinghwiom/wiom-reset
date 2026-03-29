# Enforcement Verification Standard (EVS) v1.0

**Status:** LOCKED
**Date:** March 19, 2026
**Scope:** Deterministic proof standard for integrity violations. B2/FPV path only.
**Authority:** Founder
**Referenced by:** Enforcement OS v1.6 (BDN-ENF-03, INV-ENF-17)
**Prerequisite for:** Enforcement OS + Exit OS build specs (P0 dependency)

---

## §1 Objective

EVS defines a deterministic, system-verifiable standard of proof for integrity violations such that FPV decisions are made without discretion, based on predefined evidence rules that are sufficient to justify irreversible consequences.

This combines three layers:

1. **Protection** — no punishment without sufficient proof
2. **Completeness** — what counts as proof is fully defined
3. **Determinism** — same inputs produce same outcome, no human judgment

EVS is not a policy document. It is the legal-grade proof system inside an autonomous operating system with irreversible consequences and no human override.

---

## §2 Scope

EVS governs ONLY:

- FPV determination for B2 integrity exit path
- Evidence classification and sufficiency rules
- Deterministic decision output

EVS does NOT:

- Detect violations (Quality OS and Enforcement OS pattern detection do that)
- Decide penalties (Exit OS does that)
- Handle operational disputes
- Govern performance-track enforcement (that is cycle-based, not EVS)
- Define the violation taxonomy (Partner System Fundamentals v1.3 does that)

---

## §3 Core Principles

1. **Outcome, not intent.** EVS evaluates whether a violation occurred, not whether the CSP meant to do it. Consistent with Partner System Fundamentals §3: "Outcome matters, not intent."

2. **System-verifiable only.** All evidence must be verifiable by the system without human interpretation. If a human must judge "is this evidence convincing?" — it is not EVS-grade evidence.

3. **Reconstructible from system truth.** All EVS decisions must be reconstructible from system event logs and verifiable artifacts. No external-only evidence may independently trigger FPV_CONFIRMED. The Event Log (SS-03) is the source of truth.

4. **No appeal on the rule. Correction on the data.** Partner System Fundamentals §11 says "No appeal or review mechanism exists." BDN-ENF-03 allows one appeal with new evidence within P_FPV_APPEAL_WINDOW. These are compatible: the rule is not appealable. The data may be correctable if factually wrong. This is a data correction, not a review of the decision.

5. **Monotonic decisions.** Once FPV_CONFIRMED is emitted, it cannot downgrade except via the formal appeal mechanism (§7.2). No informal reversal. No "quiet withdrawal." The determination stands until explicitly reversed through the appeal path with new evidence.

---

## §4 Layer 0 — Violation Taxonomy (LOCKED — from Partner System Fundamentals v1.3)

EVS does not define violation types. The 9 Fundamental Principles are the closed, locked taxonomy. EVS adds evidence rules per principle. No additions. No modifications.

| VIO | Principle | Description | Partner Doc Severity |
|---|---|---|---|
| VIO-01 | P1: Direct User Dealings | Disintermediation — serving Wiom users outside Wiom system | Disablement → 30-day auto-exit |
| VIO-02 | P2: Off-System Payments | Accepting payment outside authorized system flows | Disablement → auto-exit |
| VIO-03 | P3: Lead Manipulation | Fabrication, suppression, diversion of leads | Immediate removal |
| VIO-04 | P4: System Data/Asset Tampering | Intentional modification/damage/misuse of data or devices | **Permanent removal (no re-entry)** |
| VIO-05 | P5: Unauthorized System Bypass | Creating outcomes by bypassing defined system flows | Disablement → 30-day auto-exit |
| VIO-06 | P6: Off-System Outcome Influence | Influencing user decisions outside system-defined flows | Routing=0 → 30-day auto-exit |
| VIO-07 | P7: Identity/Access Misuse | Sharing or misusing login credentials or system access | Disablement → auto-exit |
| VIO-08 | P8: Service Data Fabrication | Manipulating measurement systems for false outcomes | **Permanent removal (no re-entry)** |
| VIO-09 | P9: Non-Participation | No system-logged participation for 24 consecutive hours | Routing=0 → 30-day auto-exit |

**Permanent ban types:** VIO-04 and VIO-08 result in permanent removal with no re-entry. All others are exit-eligible with potential re-entry per BDN-EX-02 and the Exclusion Policy.

---

## §5 Layer 1 — Evidence Types

### 5.1 Evidence Classification

Evidence is classified into four tiers. Tier determines weight in proof threshold calculation.

**Tier A — Primary System Evidence (strongest)**
System-generated, tamper-resistant, automatically logged. No human involvement in creation.

| Evidence type | Source | Applies to VIO |
|---|---|---|
| Event Log traces (ESR) | Event bus / Fivetran CDC → Snowflake | All |
| Transaction traces (payment flows) | Payment gateway + RECHARGE_VALIDATOR logs | VIO-02 |
| Device telemetry (NetBox) | Router health, traffic patterns, connection state | VIO-01, VIO-04, VIO-08 |
| System state inconsistencies | Expected vs actual state divergence | VIO-03, VIO-05, VIO-08 |
| Authentication logs | Login timestamps, IP, device fingerprint | VIO-07 |
| Allocation + conversion records | D&A routing events + CL install outcomes | VIO-03, VIO-06 |

**Tier B — Corroborative Evidence**
System evidence that strengthens a primary signal through cross-system alignment. Not sufficient alone.

| Evidence type | Source | Applies to VIO |
|---|---|---|
| Cross-system matching signals | Two independent services confirm same anomaly | All |
| Temporal correlation | Events from different systems align in time window | All |
| Pattern consistency | Same anomaly across multiple connections/customers | VIO-01, VIO-03, VIO-06 |
| Customer complaint correlation | Multiple independent customer reports matching pattern | VIO-01, VIO-06 |

**Tier C — Supporting Evidence**
Non-system evidence that supports but cannot independently drive FPV.

| Evidence type | Source | Applies to VIO |
|---|---|---|
| Geotagged photos/screenshots | CSP app or field agent (with metadata) | VIO-04 |
| Field inspection reports | Wiom field team (structured, timestamped) | VIO-04 |
| Customer statements (structured) | Customer app submission (not verbal) | VIO-01, VIO-06 |

**Tier X — Excluded Evidence (NEVER sufficient)**
These may not independently trigger or confirm FPV under any circumstance.

| Evidence type | Why excluded |
|---|---|
| Verbal claims (any party) | Not reconstructible, not verifiable |
| Unverified screenshots | Easily fabricated |
| Single-party assertions without system corroboration | Insufficient objectivity |
| Social media posts | Not system-verifiable |
| Anonymous tips | No accountability, no verification path |
| Evidence not reconstructible from Event Log or verifiable artifacts | Violates §3 Principle 3 |

### 5.2 Reconstructibility Rule

Every piece of evidence used in an FPV determination must satisfy:

> The evidence is either (a) directly present in the system Event Log, or (b) a verifiable artifact (photo, device diagnostic) whose existence and metadata are logged in the system.

If evidence cannot be traced to a system record, it is Tier X (excluded).

---

## §6 Layer 2 — Proof Thresholds (Per Violation Type)

### 6.1 General Threshold Formula

FPV_CONFIRMED requires:

```
(≥ 2 independent Tier A signals)
OR
(1 Tier A signal + ≥ 1 Tier B signal)
```

**Independence definition:** Independent signals must originate from different system subsystems (e.g., telemetry vs payment vs allocation vs authentication). Two logs from the same subsystem (e.g., two different event log entries from DAS) count as one signal, not two. Cross-subsystem alignment is what creates evidentiary weight.

FPV_NOT_CONFIRMED if threshold not met and P_FPV_EVIDENCE_WINDOW has elapsed.

FPV_INCONCLUSIVE if evidence is partial and P_FPV_EVIDENCE_WINDOW has not elapsed (time-bounded — auto-resolves to NOT_CONFIRMED at window expiry).

**No single signal, regardless of tier, may independently confirm FPV.** This is the single-signal prohibition.

**Exception — VIO-09 only:** Non-participation is proven by verified absence of system-logged activity for 24 consecutive hours. Absence of evidence IS the evidence. VIO-09 is the only violation where a single Tier A signal (confirmed zero logged actions + system self-check) is sufficient. This exception exists because VIO-09's evidence is structurally different from all other violations — it proves a negative, not a positive.

### 6.2 Per-Violation Evidence Rules

**VIO-01: Direct User Dealings (Disintermediation)**
- Primary signals: telemetry shows active service on connection where CL OS = DEACTIVATED or PAUSED; payment records show off-system revenue flow; customer reports structured via app.
- Threshold: 2 Tier A (e.g., telemetry + payment trace) OR 1 Tier A + customer complaint correlation (Tier B).

**VIO-02: Off-System Payments**
- Primary signals: transaction trace showing payment outside gateway; customer complaint with payment receipt (structured submission).
- Threshold: 1 Tier A (must be a system-verified transaction mismatch — gateway expected vs actual divergence) + 1 Tier B (must corroborate user/service linkage — e.g., customer confirms payment to CSP for Wiom service). Generic payment anomalies without service linkage are insufficient.

**VIO-03: Lead Manipulation**
- Primary signals: D&A allocation records show leads accepted but never actioned (distinct from low conversion per BDN-DA-01); system state shows leads diverted (allocation → different CSP without system trigger); fabricated CONNECTION_REQUEST events.
- Threshold: 2 Tier A (allocation records + state inconsistency) OR 1 Tier A + pattern across ≥3 leads (Tier B).

**VIO-04: System Data/Asset Tampering**
- Primary signals: device diagnostic showing hardware modification; telemetry inconsistency (device reports impossible state); system data records showing unauthorized modification.
- Threshold: 2 Tier A. Supporting: field inspection report (Tier C) may supplement but not replace primary.
- **Note:** VIO-04 = permanent removal. Evidence standard is highest.

**VIO-05: Unauthorized System Bypass**
- Primary signals: system state shows outcome without preceding required steps (e.g., RESOLVED without ASSIGNED → work → verification sequence); event log gap where flow was expected.
- Threshold: 2 Tier A (state inconsistency + event log gap confirmation).

**VIO-06: Off-System Outcome Influence**
- Primary signals: pattern of customer actions (cancellation, migration) temporally correlated with CSP contact outside system; customer structured complaint reporting off-system influence.
- Threshold: 1 Tier A (pattern detection) + 1 Tier B (customer complaint correlation across ≥2 independent customers). **Hard rule: single-customer evidence is insufficient for VIO-06 under any circumstance.** Minimum two independent customers required for corroboration. Pattern alone insufficient — requires multi-customer corroboration.

**VIO-07: Identity/Access Misuse**
- Primary signals: simultaneous login from different geographic locations; login from unregistered device; access pattern inconsistent with single-user behavior.
- Threshold: 2 Tier A (auth log anomaly + geographic/device inconsistency).

**VIO-08: Service Data Fabrication**
- Primary signals: telemetry data inconsistent with physical possibility (e.g., speed readings above line capacity); measurement system shows values that diverge from independent verification; timestamp manipulation detected.
- Threshold: 2 Tier A. Supporting evidence (Tier C) may supplement.
- **Note:** VIO-08 = permanent removal. Evidence standard is highest.

**VIO-09: Non-Participation**
- Primary signals: no system-logged action for 24 consecutive hours after system request. "System-logged action" is defined as ANY of:
  - CSP app login
  - Task acknowledgment (ASSIGNED → any logged action per BDN-SR-05)
  - Complaint response
  - Recharge confirmation initiation
  - System diagnostic ping response
  - Any event where csp_id appears as actor in Event Log within the 24-hour window
- Threshold: 1 Tier A (system confirms zero logged actions for 24h). No corroboration needed — absence of evidence IS the evidence. But: system must verify its own liveness (the absence is not caused by system outage).
- **System self-check (critical):** Before emitting VIO-09, system must confirm: (a) system ping was delivered (delivery confirmation), (b) CSP app was reachable (push delivery or SMS confirmed), (c) no system outage affected CSP's zone during the 24h window. If self-check fails → NOT_CONFIRMED (benefit of doubt to CSP).

---

## §7 Layer 3 — Decision Outputs

EVS produces exactly three outputs. No other output is valid.

| Output | Meaning | Consequence |
|---|---|---|
| **FPV_CONFIRMED** | Evidence meets threshold. Violation verified. | Enforcement OS triggers B2 exit. Irreversible. |
| **FPV_NOT_CONFIRMED** | Evidence does not meet threshold. Or P_FPV_EVIDENCE_WINDOW elapsed without sufficient evidence. | No integrity consequence. CSP remains in system. Evidence archived for future pattern reference. |
| **FPV_INCONCLUSIVE** | Partial evidence exists. Collection still within P_FPV_EVIDENCE_WINDOW. | Time-bounded. Auto-resolves to FPV_NOT_CONFIRMED at window expiry. No indefinite "under investigation." |

### 7.1 Decision Determinism

Given evidence set E for violation type V:
- Apply §6 threshold rules for V
- If threshold met → FPV_CONFIRMED
- If threshold not met AND window open → FPV_INCONCLUSIVE
- If threshold not met AND window closed → FPV_NOT_CONFIRMED

No discretion. No "judgment call." No committee. Same E + same V = same output, always.

### 7.2 Appeal Mechanism (Data Correction Only)

One appeal allowed per FPV_CONFIRMED, within P_FPV_APPEAL_WINDOW.

**What appeal can do:** CSP submits new system-verifiable evidence showing that the original evidence is factually incorrect (e.g., "the login was from a VPN, not a shared credential" — with system log proving VPN configuration).

**What appeal cannot do:** Challenge the rule itself. Argue intent. Request leniency. Negotiate outcome.

**Appeal evaluation:** Deterministic re-evaluation of original evidence + new evidence against the same threshold rules. If threshold no longer met → FPV_CONFIRMED reversed to FPV_NOT_CONFIRMED. If still met → FPV_CONFIRMED stands.

**Reversal propagation (critical):** If FPV_CONFIRMED is reversed via appeal:
- Enforcement OS: emit FPV_REVERSED. Integrity posture reverts to pre-FPV state.
- Exit OS: if B2 exit has not reached S4 (point of no return per BDN-EX-01) → EXIT_ABORTED. CSP restored.
- Exit OS: if B2 exit has reached S4+ → reversal cannot undo exit (connections already reallocating). CSP may re-enter via Onboarding with priority flag.
- Routing: restored to pre-FPV allocation state if exit aborted.
- Visibility: integrity flag removed from CSP profile.
- All reversal actions logged. FPV_REVERSED event carries original determination_id.

---

## §8 Time Bounds

| Parameter | Description | Default | Tier |
|---|---|---|---|
| **P_FPV_EVIDENCE_WINDOW** | Maximum time for evidence collection from detection signal | TBD | Operational |
| **P_FPV_APPEAL_WINDOW** | Maximum time for CSP to submit new evidence after FPV_CONFIRMED | TBD | Operational |

**Hard rules:**
- No indefinite "under investigation." FPV_INCONCLUSIVE auto-resolves at P_FPV_EVIDENCE_WINDOW.
- No indefinite appeal window. P_FPV_APPEAL_WINDOW is absolute.
- Evidence collected after P_FPV_EVIDENCE_WINDOW is not admissible for the original determination (may contribute to future pattern detection).

---

## §9 Auditability

Every FPV determination produces an audit package:

```
FPV_AUDIT_PACKAGE {
  determination_id:     UUID
  csp_id:               UUID
  violation_type:       VIO-01 through VIO-09
  evidence_items: [
    {
      evidence_id:      UUID
      tier:             A | B | C
      source:           (service/system that produced it)
      event_log_ref:    (Event Log reference — required for all Tier A/B)
      artifact_ref:     (optional — for Tier C)
      timestamp:        ISO 8601
    }
  ]
  threshold_applied:    (which §6 rule)
  threshold_met:        boolean
  output:               FPV_CONFIRMED | FPV_NOT_CONFIRMED | FPV_INCONCLUSIVE
  determination_timestamp: ISO 8601
  appeal_status:        NONE | PENDING | UPHELD | REVERSED
  appeal_evidence:      (if applicable)
}
```

**Reconstructibility guarantee:** Any FPV determination can be independently reconstructed by replaying the evidence_items against the threshold rules. If reconstruction produces a different output, the determination is invalid.

---

## §10 Prohibited Practices

EVS explicitly forbids:

1. **Human override of FPV decision.** No person — including the founder — may override an EVS output. The system decides.
2. **Single-signal conviction.** No single piece of evidence, regardless of how compelling, may independently confirm FPV. Minimum two independent signals (§6.1).
3. **Indefinite investigation.** FPV_INCONCLUSIVE auto-resolves. No open-ended state.
4. **Retroactive reinterpretation.** Evidence is evaluated against the threshold rules in effect at the time of detection. Rule changes do not retroactively affect past determinations.
5. **External-only evidence.** Evidence not reconstructible from system truth is Tier X (excluded). It cannot drive FPV.
6. **Intent-based determination.** EVS evaluates outcomes, not intentions. "I didn't mean to" is not relevant.
7. **Verbal or informal evidence.** All evidence must be system-logged or formally captured in a verifiable artifact.

---

## §11 Interaction with Other OSes

| OS | Interaction |
|---|---|
| **Enforcement OS v1.6** | Consumes EVS output (FPV_CONFIRMED/NOT_CONFIRMED). EVS is invoked when Enforcement integrity track is triggered. INV-ENF-17: no FPV outside EVS rules. |
| **Exit OS v1.7** | B2 exit requires FPV_CONFIRMED per EVS. No integrity exit without EVS-grade proof. |
| **Quality OS v1.9** | Quality detects patterns. Enforcement evaluates. EVS proves. Quality does not invoke EVS directly. |
| **Partner System Fundamentals v1.3** | Layer 0 taxonomy. EVS adds evidence rules. Partner-visible consequences defined there. |
| **Exclusion Policy** | VIO-04 and VIO-08 FPV_CONFIRMED → permanent ban per Partner Fundamentals. All others → exit-eligible. |

---

## §12 Version History

| Version | Date | Change | Author |
|---|---|---|---|
| **v1.0** | **2026-03-19** | **Initial draft. 9 violation types from Partner System Fundamentals v1.3. 4 evidence tiers (A/B/C/X). Per-violation evidence rules. General threshold formula (2×A or 1A+1B). 3 decision outputs. Audit package. 7 prohibited practices. P9 system self-check. Appeal = data correction only. Reconstructibility guarantee.** | **Satyam + Claude** |

---

*Enforcement Verification Standard v1.0 | March 19, 2026 | Wiom Internal*
