# BUILD SPEC DESIGN GAPS — What Governance + Architecture Cannot Produce

**Purpose:** When generating a build spec from governance + architecture docs, ~35% of the content requires human system designer (SD) judgment. This document catalogs exactly WHAT those gaps are, so the SD knows where their work is needed instead of discovering gaps during build.

**Derived from:** Blind regeneration test of Enforcement Service build spec (2026-03-28). Governance v2.0 + ESR v2.20 + RR v1.11 + Scaffold v2.17 + CEF v2.0 + SPR v1.17 + EVS v1.0 produced a 1300-line spec. Compared against the human-authored v1.1 (1452 lines). 12 categories of gaps identified.

**Applies to:** ALL services, not just Enforcement. These gap categories are structural — they arise from the nature of translating abstract governance into buildable engineering.

---

## HOW TO USE THIS DOCUMENT

When a build spec is being created (new service) or regenerated (recovery):

1. Generate the ~65% structural draft from governance + architecture docs (Skill 01, Operation B)
2. Open this document
3. For each gap category below, the SD must make an explicit design decision
4. Document each decision as a FIX item in the build spec's version history
5. No build spec passes the build-ready gate until all 12 gap categories are addressed

---

## GAP 1: Ambiguity Resolution

**What it is:** The governance doc states a rule. Multiple valid implementations exist. The SD must choose one.

**Example from Enforcement:**
- Governance: "Performance consequences delayed by Quality P15"
- Option A: ES delays event emission by P15 days
- Option B: ES emits immediately, downstream computes delay from postureChangedAt + P15
- v1.1 chose Option B (preserves ES as pure signaler, consistent with INV-ENF-03)

**SD action:** For every governance rule that implies timing, ordering, or coordination — ask: "Is there more than one valid implementation?" If yes, choose one, document the rationale as a FIX item.

**How to detect:** Look for governance language like "delayed by," "before," "after," "coordinated with," "only when." These imply sequencing that the governance doc doesn't fully specify.

---

## GAP 2: Scope Decisions (v1 vs v2 Deferrals)

**What it is:** The governance doc permits a capability. The SD decides whether to implement it in v1 or defer.

**Example from Enforcement:**
- Governance permits CI trigger on both AT_RISK_PERSISTENT and NON_COMPLIANT
- v1.1 deferred AT_RISK_PERSISTENT to v2 (NON_COMPLIANT is sufficient for v1)
- Annotated as "v1 INACTIVE" with forward-compatible enum

**SD action:** For every governance capability, ask: "Is this needed for v1 launch?" If not, explicitly defer with:
- A v1 INACTIVE annotation in the handler section
- Forward-compatible types (enums retain deferred values)
- A rationale for the deferral

**How to detect:** Look for governance language like "may also," "future amendment," "when introduced." These signal optional capabilities.

---

## GAP 3: Cross-Document Routing Gaps

**What it is:** Governance declares an input dependency. The Routing Registry doesn't route the event to this service. The SD must decide how to handle the gap.

**Example from Enforcement:**
- Governance §8.1: "Reads CI_EXIT_RECOMMENDED from CI OS"
- RR v1.11: Routes CI_EXIT_RECOMMENDED to Exit OS only, not to ES
- v1.1 solution: Built the handler, annotated as PENDING ESR/SCAFFOLD AMENDMENT

**SD action:** For every governance input dependency, cross-check against RR:
- If routed → proceed normally
- If NOT routed → build the handler structurally + annotate as PENDING AMENDMENT + create amendment ticket
- Never silently drop a governance-declared dependency

**How to detect:** Mechanical — diff governance §8.1 reads-from list against RR routing entries for this service.

---

## GAP 4: Internal Event Architecture

**What it is:** Governance says "signal downstream." The SD must decide HOW the service internally decomposes state changes before emitting the canonical outbound event.

**Example from Enforcement:**
- Governance: "When RESTRICTED, signal Compensation (bonus pause) + D&A (routing taper)"
- v1.1 creates 9 ENFORCE_TRIGGER_* internal events for in-process state machine decoupling and audit
- These internal events NEVER cross service boundaries — only ENFORCEMENT_POSTURE_UPDATED goes outbound

**SD action:** Decide whether the service needs internal event decomposition for:
- Audit trail (every state change recorded as an internal event)
- Decoupling (timer/scheduler concerns separated from state machine)
- Testing (internal events provide fine-grained test hooks)

Document the internal event list with an explicit routing prohibition: "These events must NEVER be dispatched externally."

**How to detect:** If the service has more than 3 state transitions or 2+ trigger sources (Quality + FPV), internal decomposition is likely needed.

---

## GAP 5: Evidence/Determination Engine Design

**What it is:** Governance references an external standard (EVS, CAEO, etc.) that defines abstract rules. The SD must translate those rules into a concrete schema and evaluation pattern.

**Example from Enforcement:**
- EVS v1.0 says: ">= 2 independent Tier A signals OR 1 Tier A + 1 Tier B"
- v1.1 designed: enforcement_tracks table (append-only evidence log) with track_type, evidence_tier, evidence_source, pattern_data, vio_type_candidates
- Evaluation: count independent Tier A from different evidence_source subsystems

**SD action:** For every external standard referenced by governance:
1. Read the standard fully
2. Design a storage schema that supports the standard's evaluation rules
3. Design the evaluation query/logic
4. Map each inbound signal to its evidence tier and VIO type candidates
5. Document the mapping explicitly in the consumed event handler section

**How to detect:** Look for governance references to external standards (EVS, CAEO). Look for phrases like "per [standard] criteria," "meets threshold," "determination rules."

---

## GAP 6: Precedence Edge Cases

**What it is:** Governance defines precedence rules (integrity > performance). The SD must resolve edge cases where the rules don't explicitly cover a combination.

**Example from Enforcement:**
- Governance: FPV_SUSPENDED and FPV_TERMINATED override performance state
- Edge case: What resolved posture does FPV_FLAGGED produce? (Before investigation concludes)
- v1.1 added: "FPV_FLAGGED independently produces RESTRICTED regardless of performance state"

**SD action:** For every precedence rule, enumerate ALL possible state combinations across tracks. For each combination, determine the resolved output. If any combination is ambiguous, resolve it and document as a FIX item.

**How to detect:** If the service has dual-track state machines, precedence edge cases exist. Build a truth table: all performance states × all integrity states = all resolved postures. Any empty cell = gap.

---

## GAP 7: Typed Exceptions and Error Codes

**What it is:** Governance defines invariants. The SD must decide how violations surface as typed exceptions with specific error codes.

**Example from Enforcement:**
- INV-ENF-04: "Performance and integrity tracks never merge"
- v1.1: `TrackMergeViolationException (ERR_ENF_TRACK_MERGE)`

**SD action:** For every invariant in governance §9:
1. Name a guard function (e.g., `guardTrackSeparation()`)
2. Name a typed exception (e.g., `TrackMergeViolationException`)
3. Assign an error code (e.g., `ERR_ENF_TRACK_MERGE`)
4. Decide violation handling pattern: (A) reject locally, (B) publish failure event + reject, (C) ops alert + reject

**How to detect:** Mechanical — one guard function per invariant. Count invariants in governance §9 = count of guard functions needed.

---

## GAP 8: Concrete Read/Ops Endpoint Design

**What it is:** Governance defines what actors can see (partner-facing policy). The SD must design concrete API endpoints with response payloads.

**Example from Enforcement:**
- Governance §13: "CSP sees current enforcement posture, restriction details, investigation status"
- v1.1: GET /enforcement/csp/{csp_id}/posture → `{ performanceState, integrityState, resolvedPosture, postureChangedAt, restrictionDetails: {...}, investigationStatus: {...} }`

**SD action:** For every governance visibility declaration:
1. Design a read endpoint (URL, HTTP method, auth)
2. Design the response payload (exact JSON structure)
3. Apply the governance suppression rules (what the CSP must NOT see)
4. Add pagination if the response is a list
5. Define error responses (404, 403, etc.)

**How to detect:** Look for governance §13 (partner-facing policy) or equivalent visibility sections.

---

## GAP 9: Concurrency Model

**What it is:** No upstream document specifies how concurrent events for the same entity are handled at runtime.

**Example from Enforcement:**
- v1.1: "Per-CSP sequential processing is enforced by the partitioning model. Two events for the same CSP are never processed simultaneously."

**SD action:** Decide:
- Partition key for event ordering (usually entity_id — csp_id for ES, connection_id for CLS)
- Sequential vs parallel processing model
- Optimistic locking strategy (if applicable)

Document in the handler section header.

**How to detect:** If the service processes events for the same entity from multiple sources, concurrency model is needed.

---

## GAP 10: Recovery/Counter Behavior Across State Boundaries

**What it is:** Governance defines states and transitions. The SD must resolve what happens to counters, flags, and accumulators when crossing state boundaries.

**Example from Enforcement:**
- Governance: "RECOVERY freezes count. Counter resets on COMPLIANT."
- Ambiguity: When RECOVERY ends and AT_RISK resumes, do pre-recovery counts carry?
- v1.1 resolved: "Pre-recovery window counts do NOT carry across a RECOVERY → AT_RISK cycle — counter resets to zero on recovery exit."

**SD action:** For every counter, flag, or accumulator:
1. Define behavior on each state transition (increment/freeze/reset/clear)
2. Define behavior across state boundary crossings (carry/reset)
3. Document explicitly — "resets to zero on X" is clearer than "does not carry."

**How to detect:** Look for governance parameters that count windows/cycles (E02, E03). Look for freeze/hold mechanics.

---

## GAP 11: Adversarial Test Scenarios

**What it is:** Standard conformance tests verify happy paths and single-invariant violations. Adversarial tests verify multi-invariant interactions under hostile conditions.

**Example from Enforcement:**
- ADV-ES-01: "Simultaneous performance escalation + FPV flag for same CSP. Verify precedence resolution is atomic."
- ADV-ES-CV-01: "Quality sends COMPLIANT and NON_COMPLIANT in same cycle. Verify ordering determinism."

**SD action:** After writing standard conformance tests:
1. Identify the 2-3 most dangerous concurrent scenarios
2. Design adversarial tests that exercise multiple invariants simultaneously
3. Include race conditions, duplicate events, stale signals, and out-of-order delivery

**How to detect:** If the service has >1 inbound event source AND >1 state track, adversarial scenarios exist. Count: sources × tracks = minimum adversarial surface.

---

## GAP 12: Engineering Discipline Patterns (§2D)

**What it is:** Meta-patterns that make a spec buildable — not business logic, but engineering discipline.

**What v1.1 included:**
1. OS Reference Column — maps every transition to its OS section
2. Emitted-Event Parity Table — cross-checks every event against ESR + RR
3. ESR Parity Attestation — formal confirmation of schema + authority + consumer match
4. Serialization Convention — camelCase (Java) vs snake_case (wire) rules
5. PENDING AMENDMENT STOP RULE — feature flag discipline for unresolved routing gaps
6. Pre-Code Translation Validation Checklist — 9-item check before codegen starts
7. OS Signal → ESR Event → Handler Mapping Table — full traceability

**SD action:** Include §2D in every build spec. These patterns are reusable across services — they should be in the template, not reinvented per service.

**Recommendation:** Add these 7 patterns to Service_Build_Spec_Template_v2_5 so they become standard, not SD-dependent.

---

## SUMMARY: THE 65/35 SPLIT

| Source | What it produces | % of build spec |
|---|---|---|
| Governance + Architecture (mechanical) | States, transitions, invariants, events, payloads, routing, parameters, boundaries, basic tests | ~65% |
| System Designer (judgment) | Ambiguity resolution, scope decisions, internal architecture, evidence engine, precedence edge cases, error codes, API design, concurrency, counter behavior, adversarial tests, engineering discipline | ~35% |

**Neither part is optional.** The mechanical 65% provides the skeleton. The human 35% makes it buildable. The governance/technical split is valid — the OS should carry only the governance (the 65% source). The 35% is the SD's job, documented in the build spec.

---

## VERSION TRACKING

| Item | Version | Date |
|---|---|---|
| This gap catalog | v1.0 | 2026-03-28 |
| Derived from | ES v1.1 vs generated v2.0 comparison | 2026-03-28 |
| Validated against | PS build context, CS build context (same gap patterns observed) | 2026-03-28 |
