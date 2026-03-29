# RMS Specification Amendment — v1.2 → v1.3

**Status:** LOCKED
**Date:** March 2026
**Amends:** RMS Spec v1.2 (LOCKED)
**Supersedes:** RMS Spec v1.2
**Depends On:** Runtime Architecture v2.2 (LOCKED), Event Schema Registry v2.2 (LOCKED), Visibility OS v1.2 (LOCKED)
**Triggered By:** Compensation OS v1.7 (COMP_CONNECTION_CREDIT_ISSUED) and Payment OS v1.5 (DEPOSIT_BALANCE_UPDATED) — CSP_EARNINGS_VIEW must be extended to surface per-credit wallet ledger and deposit pool ledger for R1.

---

## Amendment Summary

RMS Spec v1.2 defined CSP_EARNINGS_VIEW as a period-level summary projection. With the addition of two new canonical events, CSP_EARNINGS_VIEW is extended with two new sub-surfaces:

1. **Earnings credit ledger** — per-credit entries from `COMP_CONNECTION_CREDIT_ISSUED`
2. **Deposit pool ledger** — running deposit balance from `DEPOSIT_BALANCE_UPDATED`

No new projection is added — both are extensions of the existing CSP_EARNINGS_VIEW. This keeps the projection count at 10.

---

## §2 Projection Catalogue — Updated Entry

**CSP_EARNINGS_VIEW** updated:

| Projection ID | Roles | Latency Tier | Primary Source Events | Description |
|---|---|---|---|---|
| `CSP_EARNINGS_VIEW` | R1, R2 | L2 (≤ P82 = 5 min) | `COMP_ENTITLEMENT_UPDATED` (CS), `COMP_SETTLEMENT_STATUS_UPDATED` (CS), `COMP_CONNECTION_CREDIT_ISSUED` (CS), `DEPOSIT_BALANCE_UPDATED` (PS) | Earnings summary + per-credit ledger + deposit pool ledger. R1: amounts and ledger entries exposed per VIS-CS-R1 and VIS-PS-R1 (Visibility OS v1.2). Formula logic suppressed. |

---

## §3.2 Per-Projection Build Logic — CSP_EARNINGS_VIEW Extended

**New trigger events added:**
- `COMP_CONNECTION_CREDIT_ISSUED` (CS)
- `DEPOSIT_BALANCE_UPDATED` (PS)

**Existing build logic steps 1–2 unchanged.**

**New build logic steps:**

**3. On `COMP_CONNECTION_CREDIT_ISSUED`:** append entry to earnings_credit_ledger for this csp_id and earning_period_id —
- credit_type, amount, connection_id (if present), program_ref (if present), issued_at, credit_sequence
- Maintain ordered ledger per earning_period_id sorted by credit_sequence
- Maintain period_total_credits: running sum of all credit amounts within earning_period_id

**4. On `DEPOSIT_BALANCE_UPDATED`:** update deposit_ledger for this csp_id —
- Append entry: entry_type, amount, netbox_id (if present), current_ledger_balance, credited_balance, claimed_balance, cash_status, updated_at
- Maintain current snapshot: devices_issued, devices_returned, devices_pending, current_ledger_balance, credited_balance, claimed_balance, cash_status
- Maintain ordered ledger sorted by entry_sequence

**R1 field exposure (per Visibility OS v1.2):**

*Earnings credit ledger — R1 exposed:*
- credit_type, amount, connection_id (when present), issued_at, earning_period_id, program_ref (label only)
- period_total_credits (running sum per period)

*Earnings credit ledger — R1 suppressed:*
- recharge_event_ref, credit_sequence (internal ordering)
- Rate Card formula, tier calculation logic

*Deposit ledger — R1 exposed:*
- entry_type, amount, netbox_id (when present), current_ledger_balance, credited_balance, claimed_balance, cash_status (PENDING_SETTLEMENT / SETTLED), devices_issued, devices_returned, devices_pending, updated_at

*Deposit ledger — R1 suppressed:*
- condition_ref, entry_sequence (internal)
- Rate Card damage factors applied by PS

**Display rule for cash_status:** RMS must surface cash_status as a machine-readable status_code on each deposit ledger entry — `PENDING_SETTLEMENT` or `SETTLED`. RMS must not hardcode display text. The UI layer translates status_code to display copy (e.g. PENDING_SETTLEMENT → "Will be paid in next settlement"). This separation is required so that display copy can be updated without RMS contract changes. Per INV-VIS-13: cash_status must always be surfaced — it may not be hidden or defaulted by the UI layer.

---

## §2.3 Projection Count — Unchanged

Projection count remains 10. CSP_EARNINGS_VIEW is extended, not split. No new projection added.

---

## Open Items — Updated

| OI | Status | Resolution |
|---|---|---|
| OI-RMS-GAP-02 | ✅ RESOLVED | Wallet ledger gap resolved. COMP_CONNECTION_CREDIT_ISSUED (CS) now consumed by CSP_EARNINGS_VIEW. Per-credit ledger buildable for R1. |
| OI-RMS-GAP-03 | ✅ RESOLVED | Deposit balance gap resolved. DEPOSIT_BALANCE_UPDATED (PS) now consumed by CSP_EARNINGS_VIEW. Deposit pool ledger buildable for R1. |

---

## Version History

| Version | Date | Changes |
|---|---|---|
| v1.3.2 | March 2026 | Correction 3: cash_status display rule updated — RMS emits status_code only (PENDING_SETTLEMENT / SETTLED), UI layer owns display text translation. Hardcoded copy removed from RMS contract. |
| v1.3.1 | March 2026 | Patch: deposit ledger display rule updated. cash_status = PENDING_SETTLEMENT displays as "Will be paid in next settlement" — not as locked/withheld. cash_status = SETTLED displays as "Paid on [date]". Per INV-VIS-13. |
| v1.3 | March 2026 | CSP_EARNINGS_VIEW extended. New trigger events: COMP_CONNECTION_CREDIT_ISSUED (CS) and DEPOSIT_BALANCE_UPDATED (PS). New build logic steps 3 and 4 added. Per-credit earnings ledger and deposit pool ledger now buildable for R1 per Visibility OS v1.2 rules. OI-RMS-GAP-02 and OI-RMS-GAP-03 resolved. Dependencies updated to RA v2.2, ESR v2.2, Visibility OS v1.2. | Satyam + Claude |
| v1.2 | March 2026 | Six synchronization fixes. CUSTODY_STATE_CHANGED added. OI-RMS-03/04/05 resolved. |
