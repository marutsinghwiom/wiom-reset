# Stage 1 — Governance Chain Verification

**What it checks:** Do all 5 architecture documents agree on events, consumers, versions, parameters?
**Tool:** `/amendmenttocode` (12-step automated check)
**When to run:** Every commit touching architecture paths. Also as first stage of any master audit.
**Time:** ~30 minutes for full run.

---

## Execution

Run `/amendmenttocode` — the full 10-step skill defined at `.claude/commands/amendmenttocode.md`.

## The 12 Steps

| Step | Check | PASS means | FAIL means |
|---|---|---|---|
| 0 | Identify what changed | Scope classified | — |
| 1 | RA Gateway — OS versions in RA §1.1 match locked OS files on disk | RA is current | Amend RA first |
| 2 | Event Set Equality — sorted event name lists match across RA, ESR, RR | No hidden divergence | Registry has drifted |
| 3 | RA↔ESR Parity — every event has matching emitter + class | Emitter authority consistent | Authority conflict |
| 4 | Consumer List Verification — ESR vs RR consumers, traced to OS | Consumers agreed | OS tiebreak needed |
| 5 | RR↔Scaffold Routing — emitted/consumed counts match per service | Scaffold reflects routing truth | Scaffold stale |
| 6 | Entity Scope Consistency — scope matches across ESR, RR, RA | Partition keys correct | Routing may partition wrong |
| 7 | SPR→Scaffold Parameter Propagation — every param in Scaffold | No codegen gap | Missing param binding |
| 8 | Version Cross-References — all docs reference current versions | Internal consistency | Stale ref found |
| 9 | Scaffold Governing OS — each service's OS version matches disk | Scaffold current | Scaffold stale |
| 10 | Build Spec Truth-Layer — emitted/consumed events in ESR/RR with correct authority | Spec implements registered truth | Missing handler or invented event |
| 11 | Document-Internal Consistency — stated counts match actual rows, header/footer/version history agree, bidirectional set comparison, Backend Architecture has redirect note | Each document agrees with itself | Internal contradiction (count mismatch, DRAFT vs LOCKED, missing event in one direction) |
| 12 | Foundation Document Deep Verification — RA §3.3 consumer staleness, SPR parameter completeness (Tier 1 flags, guards), Scaffold DB schema completeness | Foundation docs are internally complete | Consumer drift, missing CONSTITUTIONAL flags, missing DB schemas |

## Key Rules Embedded in This Stage

- **Dynamic suffix normalization (Step 2a):** RA §3.6 uses `DECLINE_PATTERN_{CSP_ID}`. ESR/RR use `DECLINE_PATTERN`. Strip suffixes before comparing.
- **Bidirectional set comparison (Step 11c):** Check A⊆B AND B⊆A. If RR includes 2 of 3 internal events, the 3rd MUST also be present.
- **Zero-cost fix rule (Step 8):** If a stale ref is in a file already in your changeset, fix it NOW — don't leave it as "non-blocking."
- **RA §3.3 is INFORMATIONAL:** Consumer lists in §3.3 are not binding. §5 Event Authority Registry + RR are authoritative.
- **Count actual rows, don't trust headline numbers (Step 11a):** Grep and count. "113 Facts" in a header might be wrong — verify by counting `| Fact |` rows.
- **Header = Footer = Version History (Step 11b):** If any says DRAFT while others say LOCKED, it's a blocker.

## What This Stage Does NOT Check

- Whether a developer can build from the spec (that's Stage 3)
- Whether CEF patterns are used (that's Stage 4)
- Whether the spec has No Invention Declaration (that's Stage 2)

---

*Stage 1 of 5 | Master Audit Execution Order*
