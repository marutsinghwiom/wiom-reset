# Backend Architecture v2.0 — Accepted Deviations

**Date:** March 23, 2026
**Confirmed by:** Satyam (SD)
**Status:** These are documented growth deviations, not bugs. BA v2.1 aligns to reality when bandwidth permits.

| # | Deviation | Current State | BA v2.0 State |
|---|-----------|--------------|---------------|
| 1 | Service count | 13 services + 5 named surfaces | 8 services |
| 2 | Named surface concept | NS1-NS5 defined in RA/Scaffold | Not defined in BA |
| 3 | Earnings/Identity services | Not in current model | Present in BA inventory |
| 4 | Event envelope fields | 10 fields per Scaffold DomainEvent | 8 fields per BA §4.5 |
| 5 | causationId | HTTP header (X-Causation-Event-Id) | Event body field |

These do not block Phase 2 or codegen. They are accepted evolutionary drift.
