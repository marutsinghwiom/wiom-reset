# SKILL: OS Governance ↔ Build Spec Split, Regeneration, and Amendment

**Purpose:** Deterministic protocol for (1) splitting any OS into governance + build spec, (2) regenerating a build spec from governance alone, and (3) propagating governance amendments into build specs with zero loss.

**When to use:**
- First-time split of any OS document into governance + build spec
- Build spec is deleted or corrupted and needs regeneration
- Governance OS is amended and build spec must be updated to match
- Audit of existing governance/build spec pair for completeness

**Prerequisite:** Skill 00 (Foundation Context) must be loaded. The operator must understand Root, Reset, and Partner primitives before working with OS documents.

**Critical understanding:** A build spec is a derived artifact assembled from multiple upstream sources — not from governance alone. The complete input set is: Governance OS + ESR + Routing Registry + Scaffold + CEF + SPR + domain-specific references. Governance provides WHAT (business rules). ESR provides the canonical event schemas. RR provides routing. Scaffold provides infra. CEF provides patterns. All are required for a complete build spec.

---

## SKILL STRUCTURE

Three operations, each following X→Y→Z per step:

```
OPERATION A: Initial Split (OS v1.x → Governance v2.0 + Build Spec v2.0)
OPERATION B: Regeneration (Governance v2.0 → Build Spec v2.0, from scratch)
OPERATION C: Amendment (Governance diff → Build Spec delta)
```

---

## THE BOUNDARY RULE (applies to all three operations)

This is the single classification rule. Every element in an OS document is either governance or technical. There is no third category.

```
GOVERNANCE (PM-owned):
  If changing it changes WHAT the system does → governance

TECHNICAL (SDE-owned):
  If changing it changes HOW the system does it → technical
```

### Classification Table (memorize — this drives all three operations)

| Element Type | Governance or Technical | Reasoning |
|---|---|---|
| State names and meanings | GOVERNANCE | States define WHAT the system can be |
| State entry conditions | GOVERNANCE | Conditions define WHEN transitions happen |
| Transition logic (from → to → condition) | GOVERNANCE | Transitions define WHAT changes are valid |
| Parameters (symbolic IDs, descriptions, values) | GOVERNANCE | Parameters calibrate business behavior |
| Invariants (what must always be true) | GOVERNANCE | Business rules that constrain the system |
| Consequence mapping (who is affected, what action) | GOVERNANCE | Business consequences of posture changes |
| Downstream precedence rules | GOVERNANCE | Business priority when consequences conflict |
| Dependency declarations (reads-from, writes-to — declaratively) | GOVERNANCE | What this OS needs and provides |
| Trade-offs with flip triggers | GOVERNANCE | Business decisions and their guardrails |
| Message block hooks (communication principles) | GOVERNANCE | Partner-facing communication |
| Partner-facing policy surface | GOVERNANCE | What CSP sees/doesn't see |
| Non-goals | GOVERNANCE | Explicit scope exclusions |
| Primitive mapping | GOVERNANCE | Constitutional alignment |
| System lever inventory | GOVERNANCE | Business levers available |
| Damage/risk classifications | GOVERNANCE | Business categorization |
| Recovery and auto-clear rules | GOVERNANCE | Business behavior on recovery |
| **Data requirements per consequence** | **GOVERNANCE** | **Business data that MUST be communicated with each consequence — expressed as requirements, not schemas** |
| Signal/event names | TECHNICAL | Implementation choice for HOW signals are transported |
| Payload schemas (field-level specs) | TECHNICAL | Implementation choice for HOW data is structured |
| Source authority matrix | TECHNICAL | Implementation of WHO can send WHAT |
| Idempotency mechanisms | TECHNICAL | Implementation of HOW duplicates are handled |
| Health proof mechanisms | TECHNICAL | Implementation of HOW health is verified |
| Degraded mode protocols | TECHNICAL | Implementation of HOW failures are handled |
| Evaluation cadence implementation | TECHNICAL | Implementation of WHEN processing occurs |
| State storage schemas | TECHNICAL | Implementation of WHERE state is persisted |
| Integration endpoint specs | TECHNICAL | Implementation of WHERE signals are sent |
| Timing/coordination mechanisms | TECHNICAL | Implementation of HOW multi-system coordination works |

### Edge Cases (things that LOOK technical but ARE governance)

| Element | Classification | Why |
|---|---|---|
| "Enforcement never evaluates faster than Quality" | GOVERNANCE | Business constraint on timing — the WHAT |
| "Counter resets on COMPLIANT only, RECOVERY freezes" | GOVERNANCE | Business rule — the WHAT |
| "PRE_EXIT requires CI_EXIT_RECOMMENDED" | GOVERNANCE | Mandatory gate — the WHAT |
| "Downstream sees single resolved posture" | GOVERNANCE | Business requirement — the WHAT |
| "Specific signal name: ENFORCE_TRIGGER_RESTRICTION" | TECHNICAL | Implementation naming — the HOW |
| "Payload field: posture_state (enum)" | TECHNICAL | Schema design — the HOW |

### Governance Language Rule

Governance docs use **signal language**, not event language:
- WRITE: "Signals Compensation to pause bonuses"
- DO NOT WRITE: "Emits ENFORCE_TRIGGER_RESTRICTION event with payload {csp_id, posture_state}"

The signal's name, transport, and schema are build spec concerns.

### Data Requirements Rule (CRITICAL for regeneration)

Every consequence in the governance doc MUST include a **Data Requirements** declaration — the business data points that must be communicated with that consequence, expressed as requirements, not schemas.

- WRITE: "FPV investigation signal must carry: which CSP, violation type, recovery source, severity, whether damage is quantifiable, estimated amount if quantifiable, evidence reference, P15 bypass confirmation"
- DO NOT WRITE: `{ fpv_type: enum, recovery_source: enum, severity: enum, damage_quantifiable: boolean, estimated_amount: number | null }`

**Why this is mandatory:** Without data requirements in governance, the SDE would not know what business data each consequence must carry — even with ESR schemas, they wouldn't know WHY each field exists or whether it's governance-required vs implementation-optional. Data requirements are the governance layer's contribution to the build spec's payload sections. ESR provides the technical schema. §6.2 provides the business justification for each field.

**Test:** If you handed the governance doc + ESR + RR + Scaffold + CEF to a new SDE who has never seen the system, could they produce a complete build spec? If no → check which upstream source is missing or incomplete.

---

## OPERATION A: Initial Split

### Purpose
Split an existing OS document (v1.x) into a governance-pure OS (v2.0) and a build spec (v2.0).

### STEP A1: Inventory the Source OS

#### X — Context
- Read the OS document end-to-end
- Note the section structure (most OS docs follow OSTF 13-section format)

#### Y — Instructions
1. List every section heading in the OS document.
2. For each section, list every discrete element (state definition, parameter, invariant, transition, etc.).
3. Count elements per section. Record the count.
4. For each element, classify as GOVERNANCE or TECHNICAL using the Classification Table above.
5. If an element contains BOTH governance and technical content (e.g., a transition row that names a specific trigger), mark it as SPLIT — the governance part stays, the technical part moves.

#### Z — Verification
- Total element count must match the source OS
- Every element must be classified as GOVERNANCE, TECHNICAL, or SPLIT
- No element classified as "unclear" — if unclear, re-read the Classification Table and edge cases

### STEP A2: Write the Governance Document

#### X — Context
- The classified inventory from Step A1
- All elements marked GOVERNANCE or the governance portion of SPLIT elements

#### Y — Instructions
1. Preserve the source OS section structure (OSTF compliance).
2. For each GOVERNANCE element, transfer verbatim. Preserve:
   - Exact state names (ENF_STATE_*, etc.)
   - Exact parameter IDs (E01-E07, etc.)
   - Exact invariant IDs (INV-ENF-01, etc.)
   - Exact trade-off IDs (T-ENF-1, etc.)
   - Exact message block IDs (MB-ENF-001, etc.)
   - Exact lever IDs (ENF_LEVER_*, etc.)
3. For SPLIT elements: rewrite in signal language. Example:
   - Source: "Trigger Emitted: ENFORCE_TRIGGER_RESTRICTION → Compensation (bonus pause) + Allocation (routing taper)"
   - Governance: "Consequences Signaled: Compensation (bonus pause) + Allocation (routing taper)"
   - The trigger name moves to the build spec
4. For TECHNICAL elements: do NOT include. They go to build spec only.
5. **For each consequence in the transition table and consequence mapping:** extract the business data requirements from the source OS's payload specifications. Translate payload fields into business-language data requirements. Example: source has `damage_quantifiable: boolean` → governance writes "whether the financial damage is quantifiable (yes/no)." This is the step that makes the governance doc self-sufficient for regeneration.
6. Add a "Governance ↔ Build Spec Boundary Rule" section at the end.
6. Update version history to note the governance extraction.
7. Preserve document certification — update wording but keep all checks.

**CRITICAL: Do not paraphrase, summarize, or reinterpret governance content. Transfer verbatim. The only changes permitted are: removing technical implementation names and replacing "emits trigger X" with "signals [target] to [action]".**

#### Z — Verification
Run this checklist against the source OS:

- [ ] All states present with exact names? Count: ___
- [ ] All entry conditions present? Count: ___
- [ ] All parameters present with IDs and descriptions? Count: ___
- [ ] All transitions present with conditions and consequences? Count: ___
- [ ] All invariants present with IDs and statements? Count: ___
- [ ] All levers present with IDs? Count: ___
- [ ] All trade-offs present with flip triggers? Count: ___
- [ ] All message block hooks present? Count: ___
- [ ] Partner-facing policy surface present?
- [ ] Non-goals present?
- [ ] Primitive mapping present with primitive IDs?
- [ ] All dependency declarations present (reads-from, writes-to)?
- [ ] All damage/risk classifications present?
- [ ] Version history preserved?
- [ ] Document certification preserved?
- [ ] Zero signal/event names in the governance doc?
- [ ] Zero payload schemas in the governance doc?
- [ ] Zero source authority matrices in the governance doc?

### STEP A3: Write the Build Spec

#### X — Context
- The classified inventory from Step A1
- All elements marked TECHNICAL or the technical portion of SPLIT elements
- The governance document from Step A2 (for traceability mapping)

#### Y — Instructions
1. For each governance consequence declaration (§6 of governance), create a signal specification:
   - Map the declarative consequence to a specific signal name
   - Define the payload schema with all required fields
   - Specify the target system and timing
2. For each governance dependency (§8 of governance), create an integration contract:
   - Define the inbound signal authority (who can send what)
   - Define the outbound signal contract (what is sent, to whom)
3. Create these build spec sections:
   - §1 Signal Specifications (consequence → signal mapping)
   - §2 Payload Schemas (all signal payloads, field-level)
   - §3 Source Authority Matrix (who can emit what)
   - §4 Idempotency Rules (dedup mechanisms per signal)
   - §5 Evaluation Cadence & Timing (implementation of governance timing rules)
   - §6 State Storage (persistence model for governance states)
   - §7 Degraded Mode (failure handling)
   - §8 Integration Contracts (per consuming OS)
   - §9 Governance-to-Implementation Traceability (mapping table)
   - §10 Implementation Freedom (explicit SDE freedom boundaries)
4. §9 Traceability: create a table mapping every governance reference to its build spec implementation.
5. §10 Freedom: explicitly list what the SDE can change without governance amendment.

**CRITICAL: Every governance consequence must have a corresponding signal spec. Every governance dependency must have a corresponding integration contract. Gaps = loss.**

#### Z — Verification
Run this checklist:

- [ ] Every consequence in governance §6 has a signal spec in build spec §1? Count match: ___
- [ ] Every signal spec in §1 has a payload schema in §2?
- [ ] Every reads-from in governance §8 has a source authority entry in build spec §3?
- [ ] Every writes-to in governance §8 has an integration contract in build spec §8?
- [ ] Governance-to-implementation traceability table (§9) covers all governance sections?
- [ ] Health obligation from governance has a mechanism spec in build spec?
- [ ] All damage types from governance §10 appear in FPV payload schema?
- [ ] No governance content in the build spec (no states, parameters, invariants, trade-offs)?

### STEP A4: Bidirectional Completeness Check

#### X — Context
- Source OS (v1.x)
- Governance document (v2.0)
- Build Spec (v2.0)

#### Y — Instructions
This is the final gate. Do BOTH directions:

**Direction 1 (Source → Targets):** For every element in the source OS, verify it exists in either governance or build spec. Use the classified inventory from Step A1.

**Direction 2 (Targets → Source):** For every element in governance and build spec, verify it traces to the source OS. Any element that doesn't trace back is an INVENTION — flag it as beneficial or erroneous.

Report format:
```
| Element | Source Location | Target (A=Gov, B=Spec) | Status |
|---|---|---|---|
| [element] | [section.line] | A §X / B §Y | PRESENT / MISSING / CHANGED / INVENTION |
```

#### Z — Verification
- [ ] Zero MISSING items (nothing lost from source)
- [ ] All CHANGED items are intentional (signal language substitution only)
- [ ] All INVENTIONS are flagged and justified
- [ ] Element count: Source = Governance + Build Spec (no gaps, no overlaps except traceability references)

---

## OPERATION B: Regeneration (Build Spec from Upstream Sources)

### Purpose
Recreate a build spec from scratch. This is the "disaster recovery" path.

### The Build Spec Is a Derived Artifact

A build spec was never derived from a single source. It is assembled from multiple locked upstream documents. The governance doc is ONE input, not the only input.

**Required upstream sources for regeneration:**

| Source | What it provides | Where to find it |
|---|---|---|
| **Governance OS** | States, transitions, invariants, consequences, parameters, data requirements, boundaries | `context/os/[domain]/base/` |
| **ESR** | Canonical event schemas — exact field names, types, required/optional for ALL events (inbound AND outbound) | `context/architecture/esr/` |
| **Routing Registry (RR)** | Who sends what to whom, HTTP endpoints, required/optional consumers | `context/architecture/Routing_Registry*` |
| **Scaffold** | Service name, Kubernetes deployment, infrastructure patterns, service-to-service mapping | `context/architecture/scaffold/` |
| **CEF** | Cross-cutting execution patterns (idempotency, auth, outbox, audit, naming) | `context/architecture/cef/` |
| **SPR** | Parameter values and binding rules | `context/architecture/spr/` |
| **Domain-specific references** | EVS (for Enforcement), CAEO (for Connection Lifecycle), etc. | Varies per OS |

**If any upstream source is unavailable:** Flag as blocked. Do not invent. The build spec cannot be fully regenerated without all sources.

### STEP B1: Gather and Cross-Reference Upstream Sources

#### X — Context
- Read ALL upstream sources listed above for the target service
- Read the governance doc fully
- Read the ESR entries for all events this service emits AND consumes
- Read the RR entries for all events routed to/from this service
- Read the Scaffold section for this service

#### Y — Instructions
1. From **governance §6.1**, list every consequence declaration → each becomes an outbound signal.
2. From **governance §8.1**, list every inbound dependency → each becomes an inbound handler.
3. From **governance §8.2**, list every output target → each becomes an integration contract.
4. Cross-reference against **ESR**: for each event (inbound and outbound), locate the ESR registration. Extract the canonical payload schema (field names, types, required/optional).
5. Cross-reference against **RR**: for each event, locate the routing entry. Extract endpoint, consumer list, required/optional flags.
6. From **Scaffold**, extract: service Kubernetes name, infrastructure dependencies, database ownership.
7. From **CEF**, extract: idempotency pattern, auth pattern, outbox pattern, naming conventions.
8. From **SPR**, extract: all parameters consumed by this service with current values.
9. From **domain-specific references** (e.g., EVS for Enforcement), extract: domain rules that affect implementation.

Count: Outbound events = ___, inbound events = ___, RR entries = ___, parameters = ___.

#### Z — Verification
- [ ] Every governance consequence has a matching ESR event registration
- [ ] Every governance inbound dependency has a matching ESR event + RR routing entry
- [ ] Scaffold lists this service with correct Kubernetes name
- [ ] All parameters from governance §5 appear in SPR
- [ ] Any mismatch between governance and ESR/RR = flag as AMENDMENT NEEDED (do not resolve silently)

### STEP B2: Assemble Build Spec Sections

#### X — Context
- Cross-referenced upstream data from B1
- The existing build spec template (if available — e.g., `context/architecture/scaffold/` may define the template)

#### Y — Instructions
Assemble the build spec using this source mapping:

| Build Spec Section | Primary Source | Supporting Sources |
|---|---|---|
| §0 Service Responsibility | Governance §1 (objective) + §14 (non-goals) | — |
| §1 Invariant Checklist | Governance §9 (invariants) | CEF (guard function patterns) |
| §2 Boundary Prohibitions | Governance §4 (boundaries) | Scaffold (infra constraints) |
| §2B Dependencies | Scaffold (infra) | CEF (shared libraries) |
| §2C Approved Inputs | Governance §8.1 (reads-from) + RR (routing entries) | ESR (event registrations) |
| §2D Structural Patterns | CEF (patterns) | ESR (parity tables), RR (routing parity) |
| §3 Handler Definitions | Governance §4 (transitions) + §6 (consequences) | ESR (inbound payload schemas), CEF (handler patterns) |
| §4 Emitted Events | Governance §6 (consequences) + §6.2 (data requirements) | ESR (outbound payload schemas — AUTHORITATIVE for field names/types) |
| §5 State Storage | Governance §3 (state definitions) | CEF (persistence patterns) |
| §6 Read Endpoints | Governance §13 (partner-facing policy) | — |
| §7 Degraded Mode | Governance §8.1 (dependencies) + governance invariants | CEF (degraded mode patterns) |
| §8 Timers/Schedulers | Governance §5 (parameters with time durations) | SPR (values) |
| §9 Traceability | All of the above | — |

**CRITICAL — Payload schema authority chain:**
- **Outbound events:** ESR schema is authoritative for field names and types. Governance §6.2 data requirements are authoritative for WHAT data must be present. If ESR and governance §6.2 disagree → flag as amendment needed.
- **Inbound events:** ESR schema is authoritative. The SOURCE service's build spec defines how the event is constructed. This service's build spec defines how it is handled. Governance only declares the dependency.

#### Z — Verification
- [ ] Every governance consequence has a handler or emitter in the build spec
- [ ] Every ESR-registered event for this service appears in the build spec (approved inputs or emitted events)
- [ ] Every RR routing entry for this service appears in the build spec
- [ ] All CEF patterns applied (idempotency, auth, outbox, naming)
- [ ] All SPR parameters referenced with correct IDs
- [ ] State storage uses exact governance state names
- [ ] Traceability table maps every build spec element to its upstream source

### STEP B3: Final Validation

#### Y — Instructions
Three-way cross-check:

1. **Governance → Build Spec:** Every governance consequence, invariant, and dependency has a corresponding build spec element.
2. **ESR → Build Spec:** Every ESR event registered to this service appears in the build spec with matching payload schema.
3. **Build Spec → Upstream:** Every element in the build spec traces to at least one upstream source. Any element that doesn't trace = INVENTION (flag it).

#### Z — Verification
- [ ] Governance coverage: 100% of consequences, invariants, dependencies covered
- [ ] ESR coverage: 100% of registered events covered
- [ ] RR coverage: 100% of routing entries covered
- [ ] Zero untraceable inventions
- [ ] No governance content leaked into build spec (no states, parameters, trade-offs)
- [ ] No ESR/governance conflicts (or all flagged as amendments)

---

## OPERATION C: Amendment Propagation

### Purpose
When the governance OS is amended, deterministically propagate the change to the build spec.

### THE BRIDGE: Amendment Classification

Every governance amendment falls into exactly one of these categories:

| Amendment Type | What Changed in Governance | Build Spec Impact | Build Spec Action |
|---|---|---|---|
| **NEW STATE** | New state added to §3 | New state in storage, new transitions, new signals | Add state to §6 storage. Add signal specs for transitions into/out of new state. Add payload schemas. Update integration contracts. |
| **STATE REMOVED** | State removed from §3 | Remove from storage, remove orphaned signals | Remove state from §6. Remove signal specs for transitions that no longer exist. Update integration contracts. Verify no dangling references. |
| **NEW TRANSITION** | New row in §4 transition table | New signal spec if consequence is new | If consequence is new: add signal spec §1, payload §2, integration contract §8. If consequence reuses existing signal: no build spec change. |
| **TRANSITION REMOVED** | Row removed from §4 | Signal may become orphaned | Check if any other transition uses the same signal. If orphaned: remove signal spec, payload, integration contract entry. |
| **NEW CONSEQUENCE TARGET** | New OS added to §6/§8.2 | New integration contract | Add integration contract §8. Add signal routing to new target. |
| **CONSEQUENCE CHANGED** | Existing row in §6 changed (different action) | Signal payload may need update | Review signal payload — if action semantics changed, update payload fields. If only target action changed (downstream's problem), no build spec change. |
| **NEW PARAMETER** | New parameter added to §5 | May affect timing, counters, thresholds | If parameter affects evaluation cadence: update §5. If parameter affects state storage (new counter): update §6. |
| **PARAMETER VALUE CHANGED** | Calibration change in §5 | Usually no build spec change | Only if the parameter changes structural behavior (e.g., fixed→variable). Pure value changes are calibration, not build spec. |
| **NEW INVARIANT** | New invariant in §9 | May require new mechanism | Assess whether invariant implies implementation. If yes: add mechanism to relevant build spec section. If invariant is governance-only (e.g., "no probation"): no build spec change. |
| **DEPENDENCY CHANGED** | §8 reads-from or writes-to changed | Source authority or integration contract update | Update §3 (source authority) or §8 (integration contracts). |
| **NEW DAMAGE TYPE** | New row in §10 | FPV payload enum update | Add new enum value to FPV trigger payload §2. |
| **HEALTH OBLIGATION CHANGED** | §8.3 changed | Health mechanism update | Update health signal spec in §2 and §5. |
| **DATA REQUIREMENT ADDED** | New data point in §6.2 for existing consequence | Payload schema needs new field | Add field to corresponding payload schema in §2. Update integration contract if consumers need the new field. |
| **DATA REQUIREMENT REMOVED** | Data point removed from §6.2 | Payload field may be orphaned | Remove field from payload schema. Verify no downstream consumer depends on it. |
| **DATA REQUIREMENT CHANGED** | Data point semantics changed in §6.2 | Payload field type or meaning may change | Update field definition. Flag as breaking change if type changed. |

### STEP C1: Classify the Amendment

#### X — Context
- The governance diff (what changed between old and new governance versions)
- The Amendment Classification Table above

#### Y — Instructions
1. Read the governance diff line by line.
2. For each change, classify it using the Amendment Classification Table.
3. Record: Amendment Type, Governance Section, Specific Change, Build Spec Sections Affected.

#### Z — Verification
- [ ] Every line in the governance diff is classified
- [ ] Every classification maps to at least one build spec action (or "no build spec change")
- [ ] No governance change is left unclassified

### STEP C2: Apply Build Spec Changes

#### X — Context
- The classified amendments from C1
- The current build spec
- The amended governance doc

#### Y — Instructions
For each classified amendment, apply the prescribed build spec action:

1. If NEW signal needed: follow B2 instructions for that specific signal.
2. If signal REMOVED: delete the signal spec, payload schema, and integration contract entries. Grep for all references to the removed signal name — remove them all.
3. If payload CHANGED: update the schema. Verify backward compatibility or note breaking change.
4. If integration contract CHANGED: update the per-OS tables in §8.
5. If source authority CHANGED: update §3 matrix.
6. Update §9 traceability table to reflect the amendment.
7. Update build spec version history with the amendment reference.

**CRITICAL: After applying changes, grep the entire build spec for any reference to the OLD version of the changed element. Stale references are the #1 source of amendment errors.**

#### Z — Verification
- [ ] Every classified amendment has been applied to the build spec
- [ ] Traceability table (§9) updated
- [ ] No stale references to pre-amendment element names/values (grep check)
- [ ] Version history updated
- [ ] Build spec still passes the B4 final validation against the NEW governance doc

### STEP C3: Amendment Confirmation

#### Y — Instructions
Produce an amendment report:

```
AMENDMENT REPORT
================
Governance Change: [version X.Y → X.Z]
Amendment Type(s): [list]
Build Spec Sections Affected: [list]
Signals Added: [count]
Signals Removed: [count]
Signals Modified: [count]
Payloads Changed: [count]
Integration Contracts Updated: [count]
Stale Reference Check: PASS / FAIL
Bidirectional Validation: PASS / FAIL
```

#### Z — Verification
- [ ] Report produced
- [ ] All counts verified by manual inspection
- [ ] Stale reference check = PASS
- [ ] Bidirectional validation = PASS

---

## WHEN DOES OPERATION C FIRE?

The bridge between governance amendment and build spec amendment is **not automatic** — it is **mandatory and tracked.**

### Amendment Protocol

```
1. PM amends governance doc (adds/removes/changes states, transitions, etc.)
2. PM commits governance doc with amendment reference in version history
3. PM creates an AMENDMENT PROPAGATION ticket:
   - Source: Governance [version]
   - Diff: [what changed]
   - Classification: [per Amendment Classification Table]
   - Affected build spec sections: [per table]
4. SDE picks up the ticket
5. SDE runs Operation C (Steps C1 → C2 → C3)
6. SDE commits build spec with amendment reference
7. SDE attaches the Amendment Report to the ticket
8. Ticket is closed only when C3 verification passes
```

### Guardrails

- **No governance commit without propagation ticket.** If PM amends governance, a ticket must be created in the same PR/commit.
- **No build spec change without governance backing.** If SDE needs to change a signal name or payload, they check: does this change WHAT (governance amendment needed first) or HOW (build spec change is sufficient)?
- **Stale build spec detection.** If governance version > build spec's "Governance Authority" version reference → build spec is stale. Block code generation until propagation is complete.
- **Regeneration as escape hatch.** If propagation history is unclear or trust is low, run Operation B (full regeneration from governance). Compare regenerated spec against current spec. Differences = drift.

---

## CONTEXT BUDGET GUIDANCE

- **For initial split (Operation A):** Full context read of source OS required. Budget ~50K tokens for large OS docs (CL OS) or ~15K for compact ones (Enforcement OS).
- **For regeneration (Operation B):** Governance doc + ESR entries + RR entries + Scaffold section + CEF + SPR. Budget ~40K tokens (multiple upstream sources).
- **For amendment (Operation C):** Governance diff + affected sections of build spec + ESR/RR entries for affected events. Budget ~15K tokens.

---

## VERSION TRACKING

| Item | Version | Last verified |
|---|---|---|
| This skill | v1.0 | 2026-03-28 |
| Classification Table | v1.0 | Verified against Enforcement OS v1.6 split |
| Amendment Classification Table | v1.0 | Verified against Enforcement OS v1.6 split |

If the OSTF format changes or new OS section types are introduced, update the Classification Table.
