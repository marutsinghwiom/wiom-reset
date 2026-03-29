# Master Audit — Execution Guide

**Purpose:** Run a complete project-wide audit covering governance consistency, template compliance, handler completeness, CEF conformance, and stale reference cleanup.
**When to run:** Before major milestones (codegen start, registry lock, Scaffold re-lock). Also after any batch of architectural changes.
**Total time:** ~4-6 hours for full 5-stage audit across all 15 specs.
**Established:** March 24, 2026 — after the first full master audit uncovered 200+ gaps.

---

## Execution Order (Sequential — Each Stage Depends on Prior)

```
Stage 1: Governance Chain Verification
    ↓ (must PASS before Stage 2 is meaningful)
Stage 2: Template v2.5 Compliance
    ↓ (must PASS before Stage 3 is meaningful)
Stage 3: Handler Completeness (8-Question Check)
    ↓ (identifies specs needing uplift)
Stage 4: CEF Conformance
    ↓ (blocked until CEF v1.0 locks)
Stage 5: Stale Reference Sweep
    ↓ (final cleanup pass)
```

**Why this order matters:**
- Stage 1 catches registry-level divergence (events, consumers, versions). If registries disagree, nothing downstream is trustworthy.
- Stage 2 catches structural gaps (missing declarations, trace tables). If a spec lacks a No Invention Declaration, it may contain invented behavior that Stage 3 would miss.
- Stage 3 catches content gaps (can you build from this?). This is where CS v1.2 → v1.3 uplift was triggered.
- Stage 4 catches cross-cutting pattern gaps (ordering, ingress, precedence). Blocked on CEF v1.0.
- Stage 5 catches version reference drift. Cheapest to fix, lowest risk — always run last.

---

## Stage Files

| Stage | File | What it checks | Time |
|---|---|---|---|
| 1 | [Stage_1_Governance_Chain_Verification.md](Stage_1_Governance_Chain_Verification.md) | 12-step `/amendmenttocode` — do all docs agree with each other AND themselves? | ~45 min |
| 2 | [Stage_2_Template_Compliance.md](Stage_2_Template_Compliance.md) | 7 checks per spec — No Invention Declaration, Trace Table, Sign-Off, versions | ~20 min |
| 3 | [Stage_3_Handler_Completeness.md](Stage_3_Handler_Completeness.md) | SD's 8-question check — can a developer build from this? | ~30 min/spec |
| 4 | [Stage_4_CEF_Conformance.md](Stage_4_CEF_Conformance.md) | 11 CEF patterns — does the service use standard patterns? | ~15 min/spec |
| 5 | [Stage_5_Stale_Reference_Sweep.md](Stage_5_Stale_Reference_Sweep.md) | grep for old version strings in active content | ~15 min |

---

## Quick Reference: What Each Stage Catches

| Problem | Caught by Stage |
|---|---|
| Event count mismatch across RA/ESR/RR | Stage 1 (Step 2) |
| Missing consumed event handler in spec | Stage 1 (Step 10) |
| Stale OS version in RA | Stage 1 (Step 1) |
| Missing No Invention Declaration | Stage 2 (Check 1) |
| Missing OS→Spec Trace Table | Stage 2 (Check 2) |
| Stale ESR version on cover page | Stage 2 (Check 5) |
| Document says LOCKED in header but DRAFT in version history | Stage 1 (Step 11b) |
| Stated "113 Facts" but actual row count is 115 | Stage 1 (Step 11a) |
| Event in RA but not in RR (one-directional miss) | Stage 1 (Step 11c) |
| Backend Architecture lists 8 services, should be 13 | Stage 1 (Step 11d) |
| RA §3.3 consumer list stale vs RR | Stage 1 (Step 12a) |
| SPR Tier 1 param missing CONSTITUTIONAL flag | Stage 1 (Step 12b) |
| Scaffold service section missing DB schema table | Stage 1 (Step 12c) |
| Handler missing authorization check | Stage 3 (Q1) |
| Handler missing guard failure behavior | Stage 3 (Q1) |
| Emitted event missing DomainEvent envelope | Stage 3 (Q2) |
| Timer with undefined failure behavior | Stage 3 (Q4) |
| Blocking OI without fallback | Stage 3 (Q5) |
| No ordering buffer implementation | Stage 4 (§1) |
| camelCase in wire payloads | Stage 4 (§8) |
| correlationId mapped to traceId | Stage 4 (§9) |
| "ESR v2.18" in active content | Stage 5 |
| Footer version mismatch | Stage 5 |

---

## Build-Ready Gate (3-Gate Model)

A spec must pass ALL three gates before entering codegen:

| Gate | Maps to Stages | Tool |
|---|---|---|
| **Document consistency** | Stage 1 + Stage 2 | Automated (`/amendmenttocode`) + manual template check |
| **Completeness** | Stage 3 | Manual 8-question check (30 min/spec) |
| **Framework fit** | Stage 4 | Manual CEF conformance (blocked until CEF v1.0 locks) |

Stage 5 (stale refs) is hygiene — not a gate, but should always be clean.

---

## Related Documents

| Document | Location | Purpose |
|---|---|---|
| `/amendmenttocode` skill | `.claude/commands/amendmenttocode.md` | Stage 1 execution tool |
| Governance Learnings Bible | `context/learnings/Governance_Learnings_Bible.md` | Permanent rules — why each stage exists |
| CEF v2.0 (DRAFT) | `context/architecture/cef/CEF_v2_0_DRAFT.md` | Stage 4 reference — 11 patterns (namastack execution) |
| CEF v1.0 (superseded) | `context/architecture/cef/CEF_v1_0_Template.md` | Historical reference |
| Final Status Note | `context/learnings/Final_Status_Note_Mar24.md` | SD's diagnosis + task breakdown |
| CS Uplift Instructions | `context/learnings/CS_Completeness_Uplift_Instructions.md` | Stage 3 remediation example |
| CLAUDE.md | `CLAUDE.md` | Commit gates + architecture hierarchy |

---

## First Audit Results (March 24, 2026)

| Stage | Result | Gaps Found | Gaps Fixed |
|---|---|---|---|
| Stage 1 | 9 PASS, 1 FAIL | 7 missing handlers, 1 RR inconsistency, RA §3.3 drift | All fixed |
| Stage 2 | 8 of 15 non-compliant | 8 specs missing declaration + trace table | All retrofitted |
| Stage 3 | CS/ONB FAIL, 4 specs Q4 FAIL | CS at summary-level, ONB weak handler, timer gap | CS uplifted, ONB deferred (product-blocked) |
| Stage 4 | All FAIL (CEF not locked) | 11 universal gaps | Blocked on Devender |
| Stage 5 | 200+ stale refs | ESR v2.18 (120+), Scaffold (35+), SPR (25+), RA (12+) | All active refs fixed |

---

*Master Audit Execution Guide | March 24, 2026 | Wiom Internal*
*Run all 5 stages. Fix everything. Then run again to verify.*
