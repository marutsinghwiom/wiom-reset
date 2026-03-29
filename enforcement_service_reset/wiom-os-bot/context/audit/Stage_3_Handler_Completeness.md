# Stage 3 — Handler Completeness (SD's 8-Question Check)

**What it checks:** Can a developer build from this spec alone without hitting a gap?
**Tool:** Manual read of each spec's §4, §5, §3.2, §2C, §12.
**When to run:** Before each spec enters the codegen queue. Also as third stage of master audit.
**Time:** ~30 minutes per spec.

---

## The 8 Questions (from SD, March 24)

For EACH spec entering codegen, answer PASS or FAIL:

| # | Question | FAIL means |
|---|---|---|
| 1 | Every consumed event in §5 has: endpoint, payload contract, auth, idempotency key, guard, failure behavior? | Engineer hits a gap mid-build, invents behavior |
| 2 | Every emitted event in §4 has: full payload fields, classification, replay safety, routing targets? | Downstream services get wrong/incomplete events |
| 3 | Every state transition in §3.2 has: trigger, guard, output, failure path? | Engineer makes a judgment call on undefined transition |
| 4 | Every timer has: trigger condition, fire behavior, failure behavior? | Timer fires with undefined outcome |
| 5 | Every §12 blocking OI is either RESOLVED or has explicit fallback locked in spec? | Engineer hits open question, stops or invents |
| 6 | CEF-dependent handlers (ordering, ingress, precedence) — is CEF v1.0 locked for those patterns? | Engineer invents local pattern |
| 7 | No Invention Declaration signed? | Spec may contain ungoverned behavior |
| 8 | Cover page version references match actual locked documents? | Engineer builds against wrong contract |

---

## Deep Dive: Q1 — The 10-Field Handler Standard

Every consumed event handler in §5 must have these 10 fields (the "PS standard"):

| # | Field | What it tells the developer |
|---|---|---|
| 1 | Published by | Which service sends this event |
| 2 | HTTP endpoint | Exact path to implement |
| 3 | State derivation | TRUTH-DERIVED or SEQUENCE-DEPENDENT — determines out-of-order handling |
| 4 | Authorization | ServiceAuthorizationFilter + which caller to verify |
| 5 | Semantic validation | Per-field validation rules + failure HTTP codes |
| 6 | Action on receipt | Step-by-step processing logic |
| 7 | Guard condition | What states/conditions block processing |
| 8 | Guard failure behavior | Specific HTTP code + log code per guard failure |
| 9 | Idempotency check | Key used, dedup mechanism, duplicate behavior |
| 10 | Retry behavior | Modulith retry expectation, idempotency requirement |

Plus: **Inbound payload fields table** — ESR envelope (9 fields) + business fields with types and Required flags.

**If a handler has fewer than 10 fields, it's incomplete.** The abbreviated 6-field format (Source, Endpoint, Required fields, Processing, State impact, Idempotency key) is NOT codegen-ready.

### How to Check Q1 Quickly

```bash
# Count fields per handler
grep -A 12 "### Consumed event:" spec.md | grep "^|" | head -12
```

If you see only 6 rows in the table, it's the old format. If you see 10 rows, it's the PS standard.

---

## Deep Dive: Q2 — Emitted Event Completeness

Every emitted event in §4 must have:
- **Classification:** CANONICAL or INTERNAL
- **Replay safety:** REPLAY-SAFE or SIDE-EFFECT-SENSITIVE
- **Full payload table** with types and Required flags
- **DomainEvent envelope fields:** eventId, aggregateType, actor, correlationId, causationId, occurredAt
- **Routing targets** with required/non-required designation

**If the payload table has only business fields (no eventId, no actor, no correlationId), it's incomplete.**

---

## Cross-Review Protocol

SD mandates cross-review: Adit runs for Mukul's specs, Mukul runs for Adit's specs.

| Spec author | Checker |
|---|---|
| Mukul (CLS, DAS, PS, QS, ES, XS, ACS, CCS) | Adit |
| Adit (CS, CIS, SRS, CAES, ONB, CRV, RV) | Mukul |

---

## Known Results from March 24 Audit

| Spec | Q1 | Q2 | Q3 | Q4 | Q5 | Q6 | Q7 | Q8 | Overall |
|---|---|---|---|---|---|---|---|---|---|
| CLS v1.5 | PASS | PASS | PASS | PASS | PASS | FAIL | PASS | PASS | Ready (minus CEF) |
| DAS v1.4 | PASS | PASS | PASS | PASS | PASS | FAIL | PASS | PASS | Ready (minus CEF) |
| PS v1.4 | PASS | PASS | PASS | PASS | PASS | FAIL | PASS | PASS | Ready (minus CEF) |
| CS v1.3 | PASS | PASS | PASS | PASS | PASS | FAIL | PASS | PASS | Ready (after uplift) |
| QS v1.3.3 | PASS | PASS | PASS | FAIL* | PASS | FAIL | PASS | PASS | Ready (timer gap) |
| ES v1.1 | PASS | PASS | PASS | FAIL* | PASS | FAIL | PASS | PASS | Ready (timer gap) |
| XS v1.2 | PASS | PASS | PASS | FAIL* | PASS | FAIL | PASS | PASS | Ready (timer gap) |
| ACS v1.1.3 | PASS | PASS | PASS | FAIL* | PASS | FAIL | PASS | PASS | Ready (timer gap) |
| CIS v1.2 | PASS | PASS | PASS | PASS | PASS | FAIL | PASS | PASS | Ready (minus CEF) |
| SRS v1.6 | PASS | PASS | PASS | PASS | PASS | FAIL | PASS | PASS | Ready (minus CEF) |
| CCS v1.4 | PASS | PASS | PASS | PASS | PASS | FAIL | PASS | PASS | Ready (minus CEF) |
| CAES v1.3 | PASS | PASS | PASS | PASS | PASS | FAIL | PASS | PASS | Ready (format diff OK) |
| ONB v1.1 | FAIL | PASS | PASS | PASS | PASS | FAIL | PASS | PASS | 30min fix, product-blocked |
| RV v1.0 | N/A | PASS | N/A | PASS | PASS | FAIL | PASS | PASS | Ready |
| CRV v1.0 | N/A | PASS | N/A | PASS | PASS | FAIL | PASS | PASS | Ready |

*Q4 FAIL = timer table lacks explicit failure behavior column (template-level gap, not per-spec)

---

*Stage 3 of 5 | Master Audit Execution Order*
