# Build Spec Creation Plan

**Status:** ACTIVE
**Created:** March 21, 2026
**Updated:** March 21, 2026 (post-CLS merge + SD Build Execution Instructions integration)
**Template:** Service Build Spec Template v2.4 LOCKED
**Reference example:** CLS Build Spec v1.3 — this is the quality bar for every spec
**Source:** SD Build Execution Instructions v1.0
**Purpose:** Bulletproof step-by-step process for creating each service build spec. Updated after each build spec if gaps are found.

---

## Pre-Requisites (verify once before first build spec)

- [x] Build Spec Template v2.4 in repo
- [x] All 13 OS consolidated base docs in repo
- [x] SPR v1.12 in repo (183 param IDs)
- [x] ESR v2.8 in repo (118 events)
- [x] RA v2.8 in repo (14 services + 2 surfaces)
- [x] Scaffold v2.7 in repo (service sections with event tables + param bindings)
- [x] Routing Registry v1.3 in repo (116 events mapped)
- [x] EVS v1.0 + Exclusion Policy v1.0 in repo
- [x] build-specs/ directory exists in each OS directory
- [x] CLS Build Spec v1.3 as reference example
- [ ] "Depends On" headers updated in all 13 OS docs
- [ ] Per-Service Build Spec Input Checklists v1.0 in repo
- [ ] Chain Integration Test Spec v2.0 in repo
- [ ] Partner System Fundamentals v1.3 in repo
- [ ] Placeholder defaults set by Satyam for all TBD params (before code gen)

---

## Author Assignments (from SD Build Execution Instructions)

| Author | Services (7 each) | Rationale |
|--------|-------------------|-----------|
| **Mukul** | CLS, DAS, QS, ES, CCS, XS, ACS | Heavy services — complex state machines, deep registry context |
| **Adit** | CS, PS, CIS, SRS, CAES, CRV, RV | Lighter services — simpler state machines, fewer events |
| **Deferred** | ONB (Onboarding Service) | Blocked — Onboarding Flow Spec not received from Product |

**Cross-review rule:** Mukul reviews ALL of Adit's specs. Adit reviews ALL of Mukul's specs.

---

## Writing Dependency Tiers

Authors may write out of order (all locked inputs available), but review priority follows this order:

```
Tier 1 (write first): CLS, RV                — no upstream build spec dependency
Tier 2: DAS, CCS                             — consume CLS events
Tier 3: QS, ES, CIS                          — consume DAS events
Tier 4: CS, PS                               — consume QS/ES events
Tier 5: SRS                                  — consumes CAEO events
Tier 6: XS, ACS                              — consume ES/CIS events
Tier 7: CAES, CRV                            — consume CLS events
```

---

## Step-by-Step Process (per service)

### PHASE 1: Input Collection (read-only, no writing)

**Step 1.1 — Read the consolidated OS doc fully**
- File: `context/os/{name}/base/{OS_Name}_v{X.Y}_LOCKED.md`
- Extract: all states, transitions, invariants, trade-offs, failure modes, interface contracts (reads-from, writes-to), parameters, levers
- Note: any appendices (e.g., D&A Appendix B routing algorithm)
- **RULE: Read LOCKED sections only. Draft appendices are reference, not authority. If locked body and draft appendix conflict, locked body wins.**

**Step 1.2 — Read the Scaffold service section**
- File: `context/architecture/scaffold/Engineering_Scaffold_v2_8_LOCKED.md`
- Find the service section (S01-S13)
- Extract: events emitted (with routing targets), events consumed (with endpoints), parameter bindings, governing OS version

**Step 1.3 — Read relevant ESR event schemas**
- File: `context/architecture/esr/ESR_v2_8_LOCKED.md`
- For each event this service EMITS: extract full payload schema, consumers, entity scope, class, replay notes
- For each event this service CONSUMES: extract full payload schema, emitter, entity scope, validation rules
- **RULE: Include full inbound ESR payload tables in §5. Agents building deserialization DTOs need exact field names and types.**

**Step 1.4 — Read relevant SPR parameters**
- File: `context/architecture/spr/SPR_v1_12_LOCKED.md`
- For each P-number referenced in the OS doc: extract key, description, default, tier, binding model
- Separate into OWNED (this OS defines them) vs EXTERNAL-READ (another OS owns, this service reads)
- **RULE: If a parameter governs downstream behavior, it belongs in the downstream spec, not this one.**

**Step 1.5 — Read Routing Registry for this service**
- File: `context/architecture/Routing_Registry_v1_4_LOCKED.md`
- Extract: all events where this service is emitter → routing targets
- Extract: all events where this service is consumer → endpoint paths

**Step 1.6 — Check for cross-references**
- BDN v2.4: any BDNs that specifically affect this service
- EVS v1.0: if this service interacts with FPV (Enforcement, Exit)
- Exclusion Policy: if this service handles re-entry (Onboarding)
- Flow specs: INC-SPEC-01, RH-SPEC-01, RH-SPEC-02 if relevant
- CRV-SPEC-01: if this service interacts with customer recharge
- Per-Service Build Spec Input Checklists: for service-specific guidance
- BSN/EX items from Handoff Register: for service-specific build notes

### PHASE 2: Build Spec Drafting

**Agent prompt guidance:**
```
You are writing a build spec for [Service Name] using Build Spec Template v2.4.
Reference example: CLS Build Spec v1.3 — match this quality and specificity.
Fill every section. No empty cells. No bracket placeholders.
If information is ambiguous or missing from the input documents, add it to §12 (Open Issues) — do not guess.
Use camelCase for all Java record field names.
```

**Step 2.1 — §0 Single Responsibility Statement**
- Write from the OS doc §1 Objective
- One paragraph: what this service owns, what state it manages, what events it produces
- Explicit NOT responsible list from OS §2 Out of Scope

**Step 2.2 — §1 Invariant Checklist**
- Copy every INV-XX from the OS doc
- For each: specify guard function name, enforcement mechanism, violation handling pattern (A/B/C)
- Cross-check: does the Scaffold list any additional invariants for this service?
- **Use specific error codes per invariant, not generic exceptions**

**Step 2.3 — §2 Boundary Prohibitions**
- Start with the 5 universal prohibitions from template
- Add service-specific prohibitions from OS doc boundary rules
- **Include CAEO boundary prohibitions with INV-CAEO cross-refs where relevant**

**Step 2.4 — §2B Dependency Declaration**
- Start with universal dependencies from template (ApplicationEventPublisher, HttpRoutingPublisher, etc.)
- Add service-specific: timers/schedulers if needed, any HTTP reads from other services
- Explicit prohibited dependencies
- **Include Kubernetes service name**

**Step 2.5 — §2C Approved Inputs**
- List every external command (HTTP from API Gateway)
- List every consumed event (HTTP from other services via routing)
- List any timers/schedulers with full detail (trigger, interval, event emitted, idempotency key, guard)
- If no timers: explicitly state NONE
- **Document self-consumed events as explicit approved input types**
- **Timer intervals: 30 min for long timers (>7 days). 5 min for short-window timers (<7 days).**

**Step 2.6 — §3 State Model**
- §3.1: Copy exact states from OS doc §3/§4
- §3.2: Copy exact transitions with trigger, guard, failure behavior
- §3.3: Define state store schema (fields, types, mutability) — include `previousState`, `updatedAt`
- §3.4: List all SPR parameters — owned and external-read. If zero external reads, state explicitly.
- **Add centralized precedence rule section after transition table**

**Step 2.7 — §4 Event Emission Rules**
- For each event this service emits:
  - Classification: CANONICAL or INTERNAL
  - Replay safety: REPLAY-SAFE or SIDE-EFFECT-SENSITIVE
  - Java record name (camelCase), trigger condition, idempotency key
  - Emit timing: TRANSACTIONAL or COMPENSATING
  - Routing targets (from Scaffold + Routing Registry)
  - Full payload fields with types and validation (camelCase)
  - **Generic state-changed events are likely INTERNAL (audit only). Downstream uses typed events.**
  - **Separate WHY from HOW when an entity has both trigger reason and completion method**
  - **Add routing prohibition paragraph for INTERNAL events**

**Step 2.8 — §5 Event Consumption Rules**
- For each event this service consumes:
  - Published by, HTTP endpoint, state derivation pattern (SEQUENCE-DEPENDENT or TRUTH-DERIVED)
  - Authorization (ServiceAuthorizationFilter)
  - Semantic validation (beyond schema) — **must be specific enough for agent to implement**
  - Action on receipt, guard condition, guard failure behavior
  - Idempotency check with key
  - Retry behavior note
  - **Full inbound payload field table from ESR**
  - **Scope consumption by state context when same event serves different purposes**
  - **Return 200 (not 422) for events on already-terminal entities (idempotent)**

**Step 2.9 — §6 Command Interface**
- List all external-facing commands (POST endpoints from API Gateway)
- Input fields, validation, output/events published
- **Return 202 for async operations (e.g., deactivation)**
- **Dedup external commands with business keys returning 200 + existing ID**

**Step 2.10 — §7 Idempotency Rules**
- One row per operation (event handling + event publication)
- Idempotency key, dedup mechanism, behavior on duplicate
- processed_events table schema
- **External commands need business-key dedup, not just event_id**

**Step 2.11 — §8 Failure Handling**
- One row per failure scenario
- Classify: Domain / Validation / Infrastructure
- State after failure, event published, HTTP response, log code, recovery
- **Include connection-not-found (404) as explicit row**

**Step 2.12 — §9 Persistence Model**
- §9.1: State store schema (from §3.3) with audit trigger note
- §9.2: Event publication (Spring Modulith — standard) + DomainEvent interface (6 fields)
- §9.3: Idempotency store (processed_events — standard)
- §9.4: Flyway migrations (V1-V5 canonical + V6+ service-specific)
- **Include explicit audit log table schema**

**Step 2.13 — §10 Recovery Behavior**
- §10.1: Automatic recovery (standard — explicit 4-row table)
- §10.2: State reconstruction (standard — PITR + Snowflake)
- §10.3: Partition key + ordering key

**Step 2.14 — §11 Conformance Tests**
- §11.1: One test per transition in §3.2
- §11.2: Event emission tests (duplicate, schema match, transactional)
- §11.3: Idempotency test (re-dispatch)
- §11.4: Boundary violation tests (B-01 through B-04+)
- §11.5: Schema invention tests (S-01 through S-10) + service-specific tests
- §11.6: Authorization tests (A-01 through A-04)
- §11.7: Chain integration test declarations
- **Add precedence tests (concurrent event resolution)**
- **Add timer + event race tests**

**Step 2.15 — §12 Open Issues**
- List any unresolved items found during drafting
- Mark blocking vs non-blocking
- Temporary assumptions if approved

**Step 2.16 — §13 Version History + Cover**
- Fill in cover traceability (OS version, ESR version, SPR version, wave, Kubernetes name)
- Version history entry

### PHASE 3: Verification

**Step 3.1 — Cross-check completeness**
- Every state from OS doc appears in §3.1
- Every transition from OS doc appears in §3.2
- Every invariant from OS doc appears in §1
- Every emitted event from Scaffold appears in §4
- Every consumed event from Scaffold appears in §5
- Every parameter from Scaffold appears in §3.4
- Every routing target in §4 matches Routing Registry

**Step 3.2 — Cross-check consistency**
- Event names in §4/§5 match ESR v2.8 exactly (verbatim)
- Parameter P-numbers in §3.4 match SPR v1.12
- Emitter assignments in §4 match RA v2.8
- State names in §3.1 match OS doc exactly
- No invented states, events, parameters, or endpoints

**Step 3.3 — Template compliance (14 gate conditions)**
- No placeholder text `[ ]` remains
- Every §8 failure row has a structured log code
- Every §1 invariant has enforcement + violation pattern
- Every §4 event has Classification + Replay safety
- Every §5 event has State derivation + Semantic validation
- §2C Approved Inputs complete — no unlisted input types
- §2C Timer Detail complete (or NONE confirmed)
- §3.4 Parameter Bindings lists every SPR param — no unlisted params
- §9.4 Flyway migrations listed
- §11.7 Chain tests declared
- Every §5 endpoint has authorization check
- Every §5 endpoint has idempotency check
- No bracketed fill markers remain
- All 14 checked → spec ready for cross-review

### PHASE 4: Output

**Step 4.1 — Write the file**
- File: `context/os/{name}/build-specs/{Service_Name}_Build_Spec_v1_0_DRAFT.md`

**Step 4.2 — Commit and push**

**Step 4.3 — Update this plan**
- If any gaps, ambiguities, or process improvements found: update this plan BEFORE starting next service

---

## Cross-Audit Protocol (mandatory per spec)

### Discrepancy Check (Item 13 — MANDATORY before reading author's spec)

Reviewer opens ONLY the OS doc and independently answers 5 questions:

```
Q1: What triggers each state transition? (list trigger event per transition)
Q2: What is the classification of each emitted event? (CANONICAL/INTERNAL per event)
Q3: What fields are in each emitted event payload? (list per event)
Q4: What is the purpose of each consumed event? (one sentence per event)
Q5: Which parameters does this service own vs read? (list per parameter)
```

Then open the author's spec and compare answer by answer. Every mismatch is:
- **(a) OS ambiguity** → add to §12, escalate to Satyam
- **(b) One reader wrong** → fix with OS citation
- **(c) Design choice not in OS** → agree and document with rationale

**RULE: Write answers BEFORE opening the spec. No peeking. Independent reading catches different interpretations.**

### Full Review Checklist (13 items)

| # | Check |
|---|-------|
| 1 | §0 boundary correct — matches OS §1+§2 |
| 2 | §1 invariants — all present, none invented |
| 3 | §3 states/transitions — exact match to OS §4 |
| 4 | §3.4 parameters — match Scaffold Appendix B |
| 5 | §4 events emitted — count matches Scaffold, classification correct |
| 6 | §5 events consumed — count matches Scaffold, state derivation correct |
| 7 | §5 semantic validation — specific enough for agent |
| 8 | §7 idempotency — every endpoint has key, business keys for external commands |
| 9 | §8 failure — every row has log code + recovery |
| 10 | §11 tests — cover all transitions, boundaries, chains |
| 11 | 14 template gate conditions all checked |
| 12 | No scope creep — nothing outside §0 boundary |
| 13 | Discrepancy check — 5 questions independently answered |

---

## Governing Rules (from SD Build Execution Instructions)

### Rule 1: No Document Changes After Freeze + Build Blocker Log

Once Phase 0 signed off, /locked docs don't change. If issue found:
1. Stop. Log in **Build Blocker Log** (date, who, which doc, what's missing, which service).
2. Escalate to Satyam. He decides: amend + re-freeze, or work around.
3. No silent fixes. No unlogged workarounds.
4. Blocker Log reviewed every standup.

### Rule 2: Build Spec Is the ONLY Agent Input

Agent reads build spec + scaffold. NOT OS doc, NOT ESR, NOT RA. If spec incomplete → fix the spec, not the agent prompt.

### Rule 3: Independent Review Before Discussion

Reviewers work independently first, then compare. No pre-discussion. Submit independently, then merge findings.

### Rule 4: All Tests Must Be Deterministic

No flaky tests. If test passes sometimes/fails sometimes → fix test or infra. No "known flaky" list.

### Rule 5: Integration Failure Classification

Classify BEFORE debugging:
- **(a) Routing** — event not delivered → Devender
- **(b) Contract** — payload mismatch → Mukul/Adit (check spec vs code)
- **(c) State logic** — consumer rejects/wrong outcome → build spec author

### Rule 6: Quality Checkpoint After Each Batch

After each batch in Phase 3: compare one service against CLS v1.3 quality bar. Full §1-§11 comparison. If drift → fix all services in batch before next batch.

### Rule 7: Agent Hallucination Check (SPEC_NOT_TRACEABLE)

Every QA agent prompt must include:
```
CRITICAL: Flag ANY code path, method, field, endpoint, or event handler
that is not explicitly traceable to a specific build spec clause (§ number).
If you cannot point to the exact spec section that requires this code,
flag it as SPEC_NOT_TRACEABLE.
```

### Rule 8: Placeholder Defaults Before Code Gen

All TBD params get safe conservative placeholders before code gen starts. No exits, penalties, financial actions, or enforcement escalation. Most permissive safe value.

### Rule 9: No Partial Merge

Service stays on feature branch until ALL pass: CR conformance, domain tests, schema invention tests, dual QA = zero deviations.

### Rule 10: Definition of Done (Per Service)

1. All CR checks pass (CR-00-CR-08)
2. All §11 tests pass
3. Dual independent QA = zero deviations
4. Integration smoke test passes
5. No §12 open issues (except deferred Product-pending)
6. Build spec version matches code version (zero drift)

### Rule 11: Mini-Integration Sanity After Each Batch

| After batch | Sanity check |
|-------------|-------------|
| Batch 1 (RV, DAS, CCS) | Chain 3 tests 3.1-3.3 (CLS→DAS→CCS) |
| Batch 2 (QS, ES, CIS, CS, PS) | Chain 4 tests 4.1-4.3 (QS→ES→CS→PS) |
| Batch 3 (SRS, XS, ACS, CAES, CRV) | Chain 2 tests 2.1-2.3 + Chain 9 tests 9.1-9.2 |

### Rule 12: Spec Drift Check Before Handoff

Re-verify every spec vs code one final time before handoff. Any deviation = P0 fix. Zero spec-code drift in handoff package.

### Rule 13: No Scope Invention

Do not add features, refactor, or "improve" beyond what the spec says. If something seems missing, flag it in §12. Do not fill the gap.

### Rule 14: No Ungoverned Dependencies

If any build spec requires data, parameters, or events not defined in OS, ESR, or SPR, the dependency must be added to the registries before implementation. Build specs must not introduce local or implicit dependencies.

| If build spec needs... | Then... |
|---|---|
| Data from another service | Must have an ESR event or locked service contract delivering it |
| A parameter threshold | Must have a P-number in SPR |
| An event that doesn't exist in ESR | ESR must be amended first — build spec cannot invent events locally |
| A DB read from another service's store | PROHIBITED — no cross-service DB reads. Must go through event or query endpoint. |
| Telemetry or external data | Must have a canonical ESR event or locked service contract with explicit schema + versioning |

**Governing principle:** If a dependency is not in the locked registries, the registries are incomplete — not the build spec. Fix the registries first. Then the build spec references them. Never the reverse.

---

## Lessons Learned (updated after each build spec)

### CLS Build Spec (March 21, 2026)

1. **LOCKED body > DRAFT appendices.** When OS §4 (locked) conflicts with Appendix B (draft v0.3), locked wins. Build specs read LOCKED sections only.

2. **Independent authoring + cross-audit works.** Surfaced 5 real discrepancies in CLS. Every mismatch resolved with OS citation or SD decision.

3. **CL_STATE_CHANGED is INTERNAL.** Generic state-changed events are audit/analytics only. Downstream uses typed events. Pattern likely applies to other services.

4. **Separate WHY from HOW.** When entity has trigger reason + completion method, use two fields. Single enums lose information.

5. **camelCase for Java record fields.** Jackson serialization default. Consistent throughout.

6. **Timer intervals: 30 min for long timers.** 5 min only for short-window (<7 day) timers.

7. **P-numbers owned vs external-read.** If parameter governs downstream behavior, it belongs in downstream spec.

8. **Include inbound ESR payload tables.** Agents need exact field names and types for deserialization DTOs.

9. **Scope event consumption by state context.** Same event can serve different purposes in different lifecycle phases (e.g., CUSTODY_CONFIRMED = T8 only for CLS).

---

*Build Spec Creation Plan | March 21, 2026 | Wiom Internal*
