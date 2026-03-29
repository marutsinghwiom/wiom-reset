# Wiom OS Bot — Claude Code Instructions

## COMMIT GATE (BLOCKING — READ THIS FIRST)

**Before EVERY `git commit` that includes files in the architecture paths below, you MUST:**

1. Run `/amendmenttocode` (the full 10-step governance verification)
2. Wait for the result
3. If ANY step FAILs → fix the issues BEFORE committing. Do NOT commit with known failures.
4. If ALL steps PASS → run `touch .governance-verified` then proceed with `git commit`

**Architecture paths that trigger this gate:**
- `context/os/*/base/*` (OS documents)
- `context/architecture/runtime-architecture/*` (RA)
- `context/architecture/esr/*` (ESR)
- `context/architecture/Routing_Registry*` (RR)
- `context/architecture/spr/*` (SPR)
- `context/architecture/scaffold/*` (Scaffold)
- `context/architecture/cef/*` (CEF — binding engineering patterns)
- `context/os/*/build-specs/*` (Build specs)
- `context/architecture/flow-specs/build-specs/*` (Flow spec build specs — ONB)
- `context/architecture/surface-specs/build-specs/*` (Surface spec build specs — CRV)

**This is not optional.** A git pre-commit hook will block the commit if `.governance-verified` is not present. But you must NOT just touch the marker blindly — you must actually run the verification first. The marker is proof of verification, not a bypass.

**Sequence for every architecture commit:**
```
1. Make edits
2. Run /amendmenttocode
3. Fix any failures
4. Re-run /amendmenttocode until clean
5. touch .governance-verified
6. git add + git commit
7. Push
```

If committing ONLY non-architecture files (bot code, configs, etc.), skip this gate.

---

## Governance Chain Rule

The architecture authority chain is:
```
Locked OS → RA → SPR → ESR → RR → Scaffold → Build Spec + CEF → CLAUDE.md → Code → Tests
```

**Execution authority rule (v2.1):**
```
CEF defines how the system executes.
Architecture doc describes the system.
Build Spec defines the service contract.
CLAUDE.md (codegen rules) enforces agent discipline.

If Architecture doc and CEF conflict → CEF wins.
Architecture doc is aligned to CEF, not the other way around.
```

**RA is the binding gateway.** No ESR/RR/SPR/Scaffold change is valid unless RA reflects the current OS truth first. This was violated during March 22-24 and caused a full governance reset. Never repeat this.

**Amendment sequence (ALWAYS follow this order):**
1. Amend the OS document
2. Amend RA to reflect the OS change (§1.1 version, §3 consumers, §5 EA-01)
3. Amend ESR (event schema/consumers)
4. Amend RR (routing entries)
5. Amend SPR (if parameters changed)
6. Amend Scaffold (service sections, counts, param bindings)
7. Update build specs (cover page versions, affected sections)

**Never jump to step 3+ without completing step 2.**

---

## Key Rules

1. **RA-first:** Never amend ESR/RR/Scaffold without verifying RA is current
2. **RR is routing authority:** If ESR consumers ≠ RR consumers, ESR is wrong
3. **Lists not numbers:** Event counts are verified by grepping lists, not arithmetic
4. **Rule 15:** Spec never leads OS. If spec-OS divergence needed, OS amended first
5. **No invention:** Build specs translate locked OS. No behavior may be added at spec level
6. **Consistency ≠ buildability:** `/amendmenttocode` PASS means docs agree. It does NOT mean a developer can build from the spec. CEF conformance + manual completeness review are also required.
7. **Fix stale refs in touched files:** If you're editing a file and see a stale version ref, fix it. Zero marginal cost. Never leave known-stale refs in files you touched.
8. **CEF patterns are binding:** No service may invent a local implementation for any pattern covered by CEF. See `context/architecture/cef/CEF_v2_0_DRAFT.md`.
9. **CEF is executable authority:** If Architecture doc and CEF conflict, CEF wins. Architecture doc is descriptive, CEF is prescriptive.
10. **Codegen rules derive from CEF:** `context/architecture/cef/CLAUDE_v2_0.md` governs all code generation. Agent discipline, handler completeness gate, and implementation patterns live there.

## Build-Ready Gate (3 gates, not 1)

A service is NOT build-ready until it passes ALL three:

| Gate | Question | Tool |
|---|---|---|
| Document consistency | Do all 5 docs agree on events, consumers, versions? | `/amendmenttocode` (automated, every commit) |
| Completeness | Can a developer build from the spec alone without gaps? | Manual conformance review (before major gates) |
| Framework fit | Does the service use standard CEF patterns? | Manual cross-review (before codegen) |

See `context/learnings/Governance_Learnings_Bible.md` for full details.

## Architecture Hierarchy

```
OS (governance truth)
  → RA → SPR → ESR → RR → Scaffold (registries + deployment blueprint)
    → Build Spec (per-service engineering contract — WHAT)
      → CEF (cross-service execution patterns — HOW)
        → CLAUDE.md codegen rules (agent discipline)
          → Code → Tests
```

CEF is not per-service. It's the shared execution layer. Build specs say what. CEF says how.

## v2.1 Migration — Key Documents

| Document | Location | Purpose |
|---|---|---|
| CEF v1.0 (superseded) | `context/architecture/cef/CEF_v1_0_Template.md` | Historical reference |
| CEF v2.0 (DRAFT) | `context/architecture/cef/CEF_v2_0_DRAFT.md` | Binding execution patterns (namastack, Permit.io, Glue) |
| CLAUDE.md v2.0 (codegen) | `context/architecture/cef/CLAUDE_v2_0.md` | Agent codegen discipline (Java 21, 10 rules) |
| Governance Learnings Bible | `context/learnings/Governance_Learnings_Bible.md` | Permanent governance rules |

## v2.1 Decisions (Phase 0 — CONFIRMED)

| Decision | Answer | Impact |
|---|---|---|
| D-01: processed_events vs outbox_records | **Both coexist** — processed_events = consumer dedup, outbox_records = producer dispatch | CEF §1-§4 |
| D-04: Language | **Java 21** | All code examples, CLAUDE.md, PS rewrite |
| D-02: namastack ordering | Default: NO native support → CEF builds buffer | CEF §1 |
| D-03: namastack replay | Default: NO native support → CEF wraps handlers | CEF §3 |

## Current Locked Versions

| Doc | Version | Scope |
|-----|---------|-------|
| RA | v2.14 DRAFT | 119+3=122 events, 13 svc + 5 NS |
| ESR | v2.20 DRAFT | 119+3=122 events |
| RR | v1.11 DRAFT | 119+3=122 events |
| SPR | v1.17 LOCKED | 203 params |
| Scaffold | v2.17 DRAFT | 13 svc + 5 NS |
| CEF | v2.0 DRAFT | 11 patterns × 15 services |
| CLAUDE.md (codegen) | v2.0 | 10 absolute rules |

**Update this table whenever a version bumps.**

## File Naming Convention

- Locked docs: `*_v{X}_{Y}_LOCKED.md`
- Approved specs: `*_v{X}_{Y}_APPROVED.md`
- Filename version MUST match internal title, header, and footer versions
