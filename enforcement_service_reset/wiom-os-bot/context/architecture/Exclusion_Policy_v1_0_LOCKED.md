# Exclusion Policy v1.0

**Status:** LOCKED
**Date:** March 19, 2026
**Scope:** Re-entry eligibility rules after Exit OS S6 (terminal).
**Authority:** Founder
**Referenced by:** Exit OS v1.7 (BDN-EX-02), Onboarding Flow Spec (re-entry gate)
**Source:** Partner System Fundamentals v1.3 (severity tiers)

---

## §1 Objective

When a CSP reaches S6 (exit terminal) and later applies for re-entry, the system must deterministically decide: eligible or permanently banned? This policy defines that decision. No discretion. No case-by-case review.

---

## §2 Decision Rule

| Exit Reason | FPV Violation Type | Re-Entry Eligible? | Rule |
|---|---|---|---|
| B2 integrity — VIO-04 (Data/Asset Tampering) | FPV_CONFIRMED per EVS | **NO — permanent ban** | Partner Fundamentals P4: "permanent removal (no re-entry)" |
| B2 integrity — VIO-08 (Service Data Fabrication) | FPV_CONFIRMED per EVS | **NO — permanent ban** | Partner Fundamentals P8: "permanent removal (no re-entry)" |
| B2 integrity — VIO-01 through VIO-03, VIO-05 through VIO-07, VIO-09 | FPV_CONFIRMED per EVS | **Eligible after T_COOLOFF_REENTRY** | Fresh onboarding. Scrutiny flag. Prior history visible. |
| B1 forced (performance exhaustion) | CI_EXIT_RECOMMENDED | **Eligible after T_COOLOFF_REENTRY** | Fresh onboarding. Prior CI history visible. Additional scrutiny at onboarding gate. |
| B1 voluntary | CSP-initiated | **Eligible after T_COOLOFF_REENTRY** | Fresh onboarding. Standard onboarding gates. |
| Auto-exit (60-day zero users) | System-triggered | **Eligible** | Fresh onboarding. Standard gates. |
| Auto-exit (30-day unresolved integrity) | System-triggered from integrity breach | Same rules as the underlying VIO type | If underlying was VIO-04/08 → permanent. Otherwise → eligible. |
| Auto-exit (90-day capability reset) | System-triggered from performance | **Eligible after T_COOLOFF_REENTRY** | Same as B1 forced. |

---

## §3 Permanent Ban Rules

### 3.1 What "permanent" means

- No re-entry application accepted. System rejects at onboarding gate.
- No time limit. No expiry. No amnesty.
- Applies to the CSP entity (business identity), not just the individual. Reregistration under a different business name with the same principal is still banned if identity linkage is detected.

### 3.2 Identity linkage

Onboarding Service must check for linkage to permanently banned entities. To prevent false positives (shared addresses, family members, reused devices), linkage requires tiered matching:

**Strong identifiers (any ONE sufficient for linkage):**
- Same PAN
- Same GST registration
- Same Aadhaar of principal

**Weak identifiers (minimum TWO required for linkage):**
- Same business address
- Same device fingerprints
- Same bank account
- Same phone number

**Linkage rule:** Identity linkage confirmed if (≥1 strong match) OR (≥2 weak matches). Single weak match alone is insufficient — logged for ops review but does not trigger denial.

If linkage confirmed → CSP_REENTRY_DENIED (reason: IDENTITY_LINKED_TO_BANNED_ENTITY).

---

## §4 Eligible Re-Entry — Additional Gates

For non-banned CSPs applying for re-entry:

1. **Outstanding liability check:** If POST_EXIT_RECOVERABLE_DUE exists (BDN-EX-05), it must be settled or a repayment plan agreed before re-entry. Unpaid liability blocks re-entry.

2. **Prior history visibility:** Onboarding Service sees full prior record — exit reason, CI history (if any), EVS determinations (if any), performance trajectory before exit. This informs scrutiny level, not a ban.

3. **Fresh start:** No prior allocation, quality score, zone assignment, bonus tier, or continuity carries over. Clean slate operationally.

4. **Standard onboarding gates:** Same gates as any new CSP. No fast-track for returning CSPs.

---

## §5 Auditability

Every re-entry decision produces:

```
REENTRY_DECISION {
  csp_id:              UUID
  prior_exit_id:       UUID
  exit_reason:         (B1_VOLUNTARY | B1_FORCED | B2_INTEGRITY | AUTO_EXIT)
  violation_type:      (VIO-XX if applicable)
  ban_status:          (PERMANENT_BAN | ELIGIBLE)
  identity_check:      (CLEAR | LINKED_TO_BANNED — with match details)
  liability_status:    (NONE | SETTLED | REPAYMENT_AGREED | OUTSTANDING)
  decision:            (CSP_REENTRY_APPROVED | CSP_REENTRY_DENIED)
  denial_reason:       (if denied — PERMANENT_BAN | IDENTITY_LINKED | OUTSTANDING_LIABILITY | FAILED_ONBOARDING_GATE)
  timestamp:           ISO 8601
}
```

---

## §6 What This Policy Does Not Cover

- **Performance thresholds for re-entry:** Onboarding Flow Spec (committed, not yet produced) defines what a re-entering CSP must demonstrate.
- **Zone eligibility after re-entry:** D&A OS governs routing. Re-entering CSP is a new CSP for allocation purposes.
- **Deposit and commercial terms:** Commercial and Payment OS govern.

---

## §7 Version History

| Version | Date | Change | Author |
|---|---|---|---|
| **v1.0** | **2026-03-19** | **Initial. Permanent ban for VIO-04/VIO-08. Eligible re-entry for all others. Identity linkage check. Outstanding liability gate. Deterministic decision. Consistent with Partner System Fundamentals v1.3.** | **Satyam + Claude** |

---

*Exclusion Policy v1.0 | March 19, 2026 | Wiom Internal*
