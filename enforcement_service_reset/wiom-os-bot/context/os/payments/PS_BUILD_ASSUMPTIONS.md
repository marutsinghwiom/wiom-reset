# Payment Service (PS) — Build Assumptions & Open Questions

**Date:** March 27, 2026
**Context:** PS is the first service built on v2.1 patterns (namastack-outbox, Permit.io, Glue, Java 21)
**Build Spec:** PS Build Spec v1.5 (APPROVED)
**Status:** PENDING SD REVIEW — all assumptions below need Satyam's sign-off before production

---

## Questions Asked & Answers Given

### Q1: Build spec version — v1.4 vs v1.5
**Question:** PS Build Spec v1.4 was written against Spring Modulith patterns. Should we update to v1.5 first or build from v1.4 translating patterns?
**Answer:** SD provided PS Build Spec v1.5 (execution-layer updated). Build from v1.5 directly.
**Assumption:** v1.5 is treated as the canonical behavioral authority for this build.

### Q2: Test strategy — module-level vs service-level
**Question:** Wallet L1+L2 test strategy covers the wallet module (multi-service). Should tests come from that or §11?
**Answer:** Wallet tests are module-level. For PS first pass, bifurcate only PS-specific tests from §11 of the build spec. Module-level tests apply when CS and other services are built.
**Assumption:** We generate tests from PS Build Spec §11 (T-01 through T-53 + ADV-PS + S-xx + A-xx). Module-level wallet tests deferred to integration phase.

### Q3: Rate Card / Unit-to-Paise conversion (ACS events)
**Question:** ACS emits amounts in "units." PS needs to convert to paise using Rate Card (RC-01 through RC-07 in SPR §16). Where does the Rate Card live?
**Answer:** Rate Card lives in SPR v1.17 §16 (RC-01 through RC-07, all Tier 1 Constitutional, owned by Commercial Governance). For now, keep everything in paise — no conversion needed in v1.
**Assumption:** All amounts in PS are paise throughout. ACS events arrive with amounts already in paise (or the conversion is deferred to when ACS service is built). No RC parameter loading in PS v1. When ACS is built, this may need revisiting.
**Risk:** If ACS emits in units (not paise), PS will need a conversion layer using RC-03 through RC-07. This is a known deferred decision.

### Q4: Withdrawal batch processing — trigger mechanism
**Question:** Spec says withdrawals evaluated at "batch time" not click time. Is the batch triggered by cron, system event, or manual ops trigger?
**Answer:** Provide BOTH: (a) a scheduler with configurable cron (pending input on exact schedule), and (b) a manual admin endpoint for JIT (just-in-time) withdrawal processing.
**Assumption:** Scheduler cron expression is externalized as a config property (default: daily at 10:00 AM IST). Manual trigger available via admin endpoint gated by @Profile("test", "qa") + @PreAuthorize("hasRole('ADMIN')") in non-production, but available to ops in production via Permit.io policy.
**Pending input:** Exact cron schedule for withdrawal batch processing (which days, what time).

### Q5: P192 (PA_WITHDRAWAL_TIMEOUT) default value
**Question:** What's the default timeout for withdrawal executions in INITIATED state?
**Answer:** 24 hours.
**Assumption:** P192 = PT24H (24 hours). Executions in INITIATED state for >24 hours auto-transition to FAILED with failure_reason = TIMEOUT, emit WITHDRAWAL_FAILED.

### Q6: SETTLEMENT_EXECUTION_COMPLETE payload gap
**Question:** v1.4 didn't have detailed emission contract for SETTLEMENT_EXECUTION_COMPLETE. Does v1.5 resolve this?
**Answer:** Yes. v1.5 includes full emission contract. Terminal-only rule: emits ONLY when (a) all tranches complete (tranche_1 + tranche_2 done), or (b) forced closure (P36 timeout). Never at Tranche 1 alone.
**Assumption:** None — spec is complete for this event.

### Q7: Build output format
**Question:** Fully compilable Maven module or source files needing assembly?
**Answer:** Fully compilable Maven module extending wiom-service-template. This is one of 14-15 services that will eventually form the complete CSP system connected to frontend renderer app.
**Assumption:** PS is built as `payment-svc` Maven module depending on wiom-event-framework + wiom-service-auth. Same structure as wiom-service-template but with real domain logic.

### Q8: Bank transfer integration (payment gateway)
**Question:** Withdrawal lifecycle needs bank integration (INITIATED → bank callback → COMPLETED/FAILED). No payment gateway spec exists yet.
**Answer:** Stub the bank integration as an interface that can be plugged in later.
**Assumption:** `BankTransferService` is a Java interface with methods `initiate(WithdrawalExecution)` and `checkStatus(withdrawalId)`. A stub implementation (`StubBankTransferService`) returns success after configurable delay. Real implementation plugged in when payment gateway is integrated.
**Risk:** Bank callback mechanism (webhook? polling?) undefined. Stub uses polling. Real integration may need webhook endpoint.

### Q9: SETTLEMENT_CORRECTION_ISSUED handler behavior
**Question:** What exactly does this handler do?
**Answer (from Mukul, confirmed against spec):**
- **PAYABLE** → credit wallet_balance immediately. Create immutable ledger entry linked to original_settlement_ref and correction_event_id. Run liability auto-adjustment if liability_balance > 0. Original settlement_records row untouched (stays COMPLETED).
- **RECOVERY_REQUIRED, sufficient balance** → debit wallet_balance. Immutable ledger entry with resolution = RECOVERABLE.
- **RECOVERY_REQUIRED, insufficient balance** → do NOT debit wallet. Immutable ledger entry with resolution = RECOVERY_DEFERRED. Insert into recovery_queue table.
**Assumption:** recovery_queue is a new table (not in the original v1.4 schema). Added in v1.5. No canonical event emitted for recovery_queue entries — ops handles recovery externally.

---

## Structural Assumptions (from CEF v2.0 + CLAUDE.md v2.0)

| # | Assumption | Source |
|---|---|---|
| SA-1 | All event emission via `ReplayAwareOutbox.schedule()` — never raw `Outbox` | CEF v2.0 §3.3 / CLAUDE.md Rule 9 |
| SA-2 | `processed_events` PK = `(event_id, partition_key)` with 5 status values | CEF v2.0 §4.2 |
| SA-3 | Permit.io PDP for routed event auth, JWT for ingress/commands | CEF v2.0 §5.1 |
| SA-4 | Late routed events return HTTP 200 (not 4xx) — namastack retry safety | CEF v2.0 §1.3 |
| SA-5 | `outbox_records` managed by namastack — PS code never reads/writes it directly | CEF v2.0 §4.1 |
| SA-6 | All wire formats use snake_case — Java records bridge via @JsonProperty | CEF v2.0 §8 |
| SA-7 | DomainEvent interface has 14 fields per CLAUDE.md v2.0 Rule 4 | CLAUDE.md v2.0 |
| SA-8 | Optimistic locking on wallet_states with version column, max 3 retries | PS Build Spec PS-B9 |
| SA-9 | INTERNAL events (LIABILITY_AUTO_ADJUSTED) do not enter outbox_records or Glue | CEF v2.0 §7 |
| SA-10 | `payment_audit_log` includes `csp_id` relationship-context column | CEF v2.0 §6.3 |

---

## Deferred Decisions (not needed for PS v1 build, but will arise)

| # | Decision | When needed |
|---|---|---|
| DD-1 | Payment gateway integration (real bank transfers) | When gateway spec is produced |
| DD-2 | ACS unit-to-paise conversion using RC parameters | When ACS service is built |
| DD-3 | Withdrawal batch cron schedule (exact days + time) | Before production deployment |
| DD-4 | Bank callback mechanism (webhook vs polling) | When gateway spec is produced |
| DD-5 | Cross-ledger transfer limits and daily caps | Product decision — not in current OS |
| DD-6 | Recovery queue processing for RECOVERY_DEFERRED corrections | Ops runbook — not in current scope |
| DD-7 | SETTLEMENT_RESERVE_MODE (PROVISIONAL vs STRICT) — P158 | v1 implements PROVISIONAL only. STRICT is v2. |

---

**Review request for SD:** Please confirm all assumptions above, especially Q3 (paise assumption), Q4 (dual trigger mechanism), Q8 (stub bank), and Q9 (recovery_queue). Flag anything that contradicts your intent.

---

*PS Build Assumptions | March 27, 2026 | Mukul + Claude*
