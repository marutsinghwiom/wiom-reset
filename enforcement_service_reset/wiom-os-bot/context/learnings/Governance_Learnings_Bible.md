# Governance Learnings Bible

**Date established:** March 24, 2026
**Status:** PERMANENT — Every rule here was learned the hard way. Violating any of them reproduces a failure that already happened.
**Applies to:** Every system designer, every code agent, every reviewer. No exceptions.

---

## Part 1 — The Three Root Causes (SD Diagnosis, March 24)

Every governance gap we've ever hit traces to one of these three failures:

### RC-1: Spec-layer invention

**What happened:** System designers improved OS-level governance at the spec layer instead of amending the OS first. CIS was the worst case (6-state to 4-state redesign at spec level without OS authority). CCS, SRS, and others had the same pattern in smaller forms.

**Rule 15:** Spec never leads OS. If a spec needs something the OS doesn't say, amend the OS first. The spec translates — it does not innovate.

**How to detect:** No Invention Declaration (checklist #22) + OS-to-Spec trace table. If a build spec §1 invariant or §3 state cannot trace to a specific OS section, it's invented.

### RC-2: Authority chain skipping

**What happened:** Every time an OS was amended, changes landed in ESR/RR/Scaffold but RA was skipped. RA became stale while Scaffold became the most accurate document — inverting the declared authority chain (OS -> RA -> ESR/RR/SPR -> Scaffold -> Build Specs).

**Rule:** RA is the binding gateway. No ESR/RR/SPR/Scaffold change is valid unless RA reflects the current OS truth first. `/amendmenttocode` enforces this.

**How to detect:** Step 1 of `/amendmenttocode` — RA Gateway Check. If RA §1.1 OS versions don't match disk, STOP.

### RC-3: Consistency without completeness

**What happened:** `/amendmenttocode` checks "do all 5 docs agree?" It never checks "can an engineer actually build from this?" Missing: ordering buffers, precedence resolution, ingress patterns, correlation vs trace ID, field naming enforcement.

**Rule:** Document consistency is necessary but not sufficient. Three gates must pass before a service is build-ready:

| Gate | Question | Who runs it | When |
|---|---|---|---|
| **Document consistency** | Do all 5 docs agree? | Automated (`/amendmenttocode`, every commit) | Every commit |
| **Completeness** | Can an engineer build from the spec alone? | Manual conformance review | Before major gates |
| **Framework fit** | Does the service use CEF patterns? | Manual cross-review | Before codegen reaches framework-dependent handlers |

A service that passes document consistency but fails completeness or framework fit is NOT build-ready.

---

## Part 2 — The CEF Gap (Why Build Specs Alone Aren't Enough)

### The missing layer

```
Before:  OS -> Build Spec -> Code              (gap: cross-cutting "how")
After:   OS -> Build Spec -> CEF -> Code        (CEF fills the "how")
```

Build specs say WHAT a service does. CEF says HOW cross-cutting concerns are implemented. Without CEF, 15 services invent 15 solutions to the same problem.

### 11 patterns CEF standardizes

| # | Pattern | What it prevents |
|---|---|---|
| 1 | Event ordering buffer | Out-of-order processing (ACTIVATED before PAUSED) |
| 2 | Precedence resolution | Same-timestamp conflicts handled differently across services |
| 3 | Replay isolation | Emitting downstream events during replay |
| 4 | Duplicate handling with status | Only tracking success, not DUPLICATE/SUPERSEDED/FAILED |
| 5 | Ingress pattern | Treating bus events and app events identically (different auth, validation, trust) |
| 6 | Audit record completeness | Missing relationship context (csp_id at time of transition) |
| 7 | Event class enum (INTERNAL) | Schema validation rejecting INTERNAL events |
| 8 | snake_case field naming | camelCase in wire payloads |
| 9 | Correlation ID vs Trace ID | Conflating domain workflow correlation with observability tracing |
| 10 | System-wide event log | Operational dependency on Snowflake (analytical store) |
| 11 | Applicability matrix | Ambiguity about which patterns apply to which services |

### How CEF relates to build specs

Every build spec must declare: "This service implements CEF v1.0 for: [list applicable sections from CEF §11 matrix]."

No service may invent a local implementation for any pattern covered by CEF. If CEF doesn't cover a needed pattern, flag it. This is binding, not advisory.

---

## Part 3 — Specific Lessons from PS v1.4 Execution (March 24)

### Lesson 1: Fix all stale refs in files you touch

**Incident:** We updated CAES Scaffold v2.12 -> v2.16 but left ESR v2.18 (stale, should be v2.19) on the very next line. Same with RR — we added a new section but left Source header referencing Scaffold v2.15.

**Rule:** When editing any file, scan the ENTIRE cover page / header for ALL stale version cross-references and fix them all. If a stale ref is in a file already in the changeset, the marginal cost of fixing it is zero. Never leave known-stale refs in files you touched.

**Enforcement:** `/amendmenttocode` Step 8 zero-cost fix rule — stale ref in a modified file escalates from "non-blocking" to "FIX NOW."

### Lesson 2: Dynamic suffix normalization in event name comparison

**Incident:** Adit's `/amendmenttocode` run reported 8 events "missing" from RA §3.6. They were all present — just with parameterized names (e.g., `DECLINE_PATTERN_{CSP_ID}` instead of `DECLINE_PATTERN`).

**Rule:** RA §3.6 uses dynamic suffixes. ESR and RR use static canonical names. Strip `_{UPPER_CASE_ID}` suffixes before comparing sets. RA §3.6 has a note about this convention.

**Enforcement:** `/amendmenttocode` Step 2a includes suffix normalization instruction.

### Lesson 3: Build specs can pass governance and still be unbuildable

**Incident:** PS Build Spec v1.4 passed all 10 `/amendmenttocode` steps (CLEAN). But a developer picking it up would immediately hit:

- **No ordering pattern:** §3.2 defines 5-level precedence table but no implementation. How does the service resolve same-timestamp collisions?
- **No ingress distinction:** `register-bank-account` from onboarding-svc uses ServiceAuthorizationFilter. But the 3 read endpoints use JWT/OAuth. These are different ingress paths with different auth, validation, and trust levels. The spec doesn't distinguish them structurally.
- **Incomplete processed_events:** PS §9.4 tracks event_id + idempotency_key + handler_name + processed_at. CEF §4 says it needs processing_status (PROCESSED/DUPLICATE/SUPERSEDED/FAILED) and PK should be (event_id, partition_key).
- **No correlation ID classification:** PS emits 5 canonical events. None are classified as standalone vs workflow-chain per CEF §9. SETTLEMENT_EXECUTION_COMPLETE is clearly workflow-chain. DEPOSIT_BALANCE_UPDATED is standalone. This was never specified.
- **No replay isolation:** What happens when PS events are replayed? Which ones suppress emission (REPLAY-SAFE) vs require state check (SIDE-EFFECT-SENSITIVE)? The replay safety tags exist in §4 but no implementation pattern for how the service enforces them.

**Rule:** Governance check (consistency) + CEF conformance (completeness) are BOTH required. One without the other is incomplete.

### Lesson 4: Read endpoints and commands need ingress classification

**Incident:** PS v1.4 added 3 read endpoints (GET wallet-summary, earnings, deposits) and 1 command (POST register-bank-account). These were added to §2C and §6/§6B but never classified per CEF §5 ingress pattern.

**Rule:** Every new endpoint must be classified:
- **Bus event** (EventController, ServiceAuthorizationFilter, enters ordering buffer)
- **Ingress command** (IngressController, API Gateway auth, enters ordering buffer, MUST produce canonical event)
- **Read endpoint** (no state mutation, no event emission, JWT/OAuth only)

The classification determines auth model, validation strictness, ordering buffer interaction, and canonical event emission requirements.

---

## Part 4 — Permanent Verification Rules

### Rule 1: RA-first amendment sequence

```
1. Amend OS
2. Amend RA (§1.1 version, §3 consumers, §5 EA-01)
3. Amend ESR
4. Amend RR
5. Amend SPR (if parameters changed)
6. Amend Scaffold
7. Update build specs
```

Never jump to step 3+ without completing step 2. Never.

### Rule 2: No partial lock

If a change affects multiple documents in the chain, ALL affected documents must be updated and locked together. Partial lock = partial truth = governance inversion by omission.

### Rule 3: Lists not numbers

Event counts are verified by grepping actual event name lists, not by comparing header numbers. Same count with different members is a hidden divergence.

### Rule 4: Three-gate build-ready check

No service is build-ready until it passes all three: document consistency + completeness + framework fit.

### Rule 5: CEF patterns are binding

No service may invent a local implementation for any pattern covered by CEF. If the service needs ordering, it uses CEF §1. If it needs precedence, it uses CEF §2. No exceptions.

### Rule 6: Ingress vs bus distinction is architectural

Bus events (service-to-service) and ingress events (app-to-service) are not the same thing. Different auth, different validation, different trust level. Every new endpoint must be classified.

### Rule 7: Consistency is necessary but not sufficient

A service that passes `/amendmenttocode` (all 10 steps) may still be unbuildable. The governance check verifies documents agree with each other. It does not verify they're sufficient to build from. That requires manual completeness review + CEF conformance.

---

## Part 5 — How These Learnings Apply to `/amendmenttocode`

The skill currently covers Layer 1 (document consistency). SD specified enhancements for P2 item 25:

### Already applied (March 24):
- Step 2a: Dynamic suffix normalization (RA parameterized names)
- Step 8: Zero-cost fix rule (stale ref in modified file = FIX NOW)

### Still needed (P2 item 25):
- Step 4: Consumer verification traces to OS (not just ESR/RR agreement)
- Step 10: Build spec truth-layer strengthened (deeper §4/§5 checks)
- New check: Field naming (camelCase in ESR payload = BLOCKER per CEF §8)
- New check: Enum membership (event_class must include INTERNAL per CEF §7)
- New check: RA §3 handling (§3.6 is INFORMATIONAL — §5 Event Authority Registry governs)

### Future consideration:
- Completeness check (can an engineer build from spec alone?) — too complex for automated check, but checklist items can be encoded
- CEF conformance check (does build spec declare CEF applicability?) — can be automated once CEF v1.0 locks

---

## Part 6 — Document Reference

| Document | Location | Purpose |
|---|---|---|
| Final Status Note | `context/learnings/Final_Status_Note_Mar24.md` | SD's diagnosis of 3 root causes + full P0/P1/P2 task list |
| CEF v1.0 Template | `context/architecture/cef/CEF_v2_0_DRAFT.md` | Cross-service implementation patterns. Devender fills, all review, Satyam signs. |
| This document | `context/learnings/Governance_Learnings_Bible.md` | Permanent rules. Every lesson learned the hard way. |
| `/amendmenttocode` | `.claude/commands/amendmenttocode.md` | 10-step governance verification skill. Layer 1 (consistency) only. |

---

*Governance Learnings Bible | March 24, 2026 | PERMANENT | Wiom Internal*
*If you're about to violate a rule in this document, you're about to reproduce a failure that already happened.*
