# Common Engineering Framework (CEF)

**Purpose:** Binding cross-service execution patterns. No service may invent a local implementation for any pattern covered by CEF.

**Authority:** CEF is executable authority. Architecture doc is descriptive. If they conflict, CEF wins.

## Documents

| Document | Status | Purpose |
|---|---|---|
| `CEF_v2_0_DRAFT.md` | DRAFT — pending consultant review | v2.1 execution patterns (namastack-outbox, Permit.io, Glue, Java 21) |
| `CEF_v1_0_Template.md` | Superseded by v2.0 | Historical reference only |
| `CLAUDE_v2_0.md` | DRAFT | Codegen discipline rules — derives entirely from CEF v2.0 |

## What CEF Defines (11 Patterns)

| # | Pattern | Scope |
|---|---|---|
| 1 | Event Ordering Enforcement | Consumer-side ordering buffer |
| 2 | Precedence Resolution | Same-timestamp conflict resolution |
| 3 | Replay Isolation | ReplayModeContext + ReplayAwareOutbox |
| 4 | Duplicate Handling & Status | processed_events + outbox_records coexistence |
| 5 | Execution-Surface Ingress | Permit.io (routed) + JWT (ingress) |
| 6 | Audit Record Completeness | PostgreSQL (real-time) + Snowflake (analytical) |
| 7 | Event Class Enum | FACT / COMMAND / PROJECTION / INTERNAL |
| 8 | Field Naming (snake_case) | System-wide, camelCase = BLOCKER |
| 9 | Correlation vs Trace ID | OutboxContextProvider, no conflation |
| 10 | System-Wide Event Log | outbox_records (operational) + Snowflake (analytical) |
| 11 | Applicability Matrix | YES/NO per service per pattern |

## Authority Chain

```
OS → RA → SPR → ESR → RR → Scaffold → Build Spec + CEF → CLAUDE.md → Code → Tests
```

CEF does not replace RA, ESR, RR, SPR, or Scaffold. It defines how services implement the patterns those documents require.

## v2.1 Decisions Embedded

- D-01: processed_events + outbox_records coexist (consumer vs producer side)
- D-04: Java 21 (records, sealed interfaces)
