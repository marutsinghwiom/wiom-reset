# Governance Chain Verification — Amendment to Code

Run this skill after ANY change to: OS documents, build specs, ESR, RR, RA, SPR, or Scaffold. This enforces the authority chain and prevents governance inversion.

## Authority Chain (MUST be respected)

```
Locked OS → RA → ESR / RR / SPR → Scaffold → Build Specs
  (truth)   (gateway)  (registries)  (deployment)  (codegen input)
```

**Rule: No downstream artifact may contain truth that its upstream authority does not ratify.**

**No Partial Lock Rule: If a change affects multiple documents in the chain, ALL affected documents must be updated and locked together in a single commit. You cannot lock RA alone and leave ESR stale. Partial lock = partial truth. Every document in the propagation path that was touched by the change must be updated atomically.**

---

## Step 0 — Identify What Changed

Determine which document was modified using `git diff` against the last commit. Classify the change:

- **OS change** → triggers full chain (RA → ESR → RR → Scaffold)
- **RA change** → triggers downstream chain (ESR → RR → Scaffold)
- **ESR/RR/SPR change** → triggers Scaffold check + upstream RA verification
- **Scaffold change** → triggers upstream verification (must not lead RA/ESR/RR)
- **Build spec change** → triggers truth-layer alignment check against OS + registries

**No Partial Lock Check:** If RA was amended but ESR/RR/Scaffold were not yet updated in the same batch → BLOCKER. All affected downstream docs must be updated before any can be locked.

---

## Step 1 — RA Gateway Check (RA must be current)

Verify RA §1.1 Service Registry OS version map matches ALL current locked OS files on disk:

```
For each service in RA §1.1:
  - Read the Governing OS version from RA
  - Find the actual OS file on disk
  - Compare versions
  - If RA is stale → BLOCKER: RA must be amended FIRST
```

**Current locked OS versions to check against:**
Find all files matching `context/os/*/base/*LOCKED*.md` and extract their title version.

Check RA file: `context/architecture/runtime-architecture/RA_v2_*_LOCKED.md`

If ANY RA OS ref is stale: **STOP. Amend RA first before proceeding.**

---

## Step 2 — Event Set Equality (not just count parity)

**Do NOT just compare counts. Compare the actual set of event names.**

Same count with different members is a hidden divergence. Extract the full sorted list of event names from each document and diff them.

### 2a — Extract event name lists

1. **RA EA-01 table:** grep all active (non-struck-through) event names from the numbered event table in §3.6
2. **ESR:** grep all `#### EVENT:` headers (excluding struck-through/removed)
3. **RR:** grep all active event names from the routing table (column 2, excluding struck-through rows)

**CRITICAL — Dynamic suffix normalization:** RA §3.6 uses parameterized names with dynamic suffixes (e.g., `DECLINE_PATTERN_{CSP_ID}`, `ZONE_DEFINITION_{ZONE_ID}`, `CSP_ZONE_ELIGIBILITY_{CSP_ID}_{ZONE_ID}`). ESR and RR use static canonical names (e.g., `DECLINE_PATTERN`, `ZONE_DEFINITION`). Before comparing sets, strip all `_{UPPER_CASE_ID}` suffixes from RA event names to normalize. Failure to do this will produce false positives — events that appear "missing" from RA but are actually present under parameterized names. RA §3.6 has a note about this convention.

### 2b — Set comparison

```
RA_list = sorted set of event names from RA
ESR_list = sorted set of event names from ESR
RR_list = sorted set of event names from RR

Diff 1: RA_list vs ESR_list → events in RA but not ESR, and vice versa
Diff 2: ESR_list vs RR_list → events in ESR but not RR, and vice versa
Diff 3: RA_list vs RR_list → events in RA but not RR, and vice versa
```

**Expected differences (document these, do not flag as errors):**
- Internal events (CL_STATE_CHANGED, PAUSE_DURATION_EXCEEDED, LIABILITY_AUTO_ADJUSTED) may appear in ESR but not RR (internal events have no routing)
- V2-reserved events (COMPLAINT_SUPPRESSION_SIGNAL) may appear in RR as reserved but not in ESR
- Deregistered events should be absent from all active lists

**Any UNEXPECTED difference → BLOCKER.** An event that exists in one registry but not another (and is not internal/reserved/deregistered) means the registries have diverged.

### 2c — Count verification

After confirming set equality, verify counts match across:
- RA header, ESR header, RR header, RR Summary Statistics
- Scaffold header (all 3 refs), Scaffold Appendix C (both rows)

---

## Step 3 — RA ↔ ESR Parity

For every event in RA §5 Event Authority Registry (EA-01 table):
- Event must exist in ESR with matching emitter
- Event class must match (Fact/Command/Projection/Internal)
- Entity scope must match

For every event in ESR:
- Must exist in RA EA-01

**Deregistered events**: Must be struck through in BOTH RA and ESR.

---

## Step 4 — Consumer List Verification (OS is the authority)

**Neither ESR nor RR is automatically authoritative over the other for consumer lists.** When they disagree, trace back to the locked OS.

- **ESR** defines the canonical event contract (payload, entity scope, classification)
- **RR** defines routing (who receives it, required/non-required, endpoint paths)
- **OS §7.2 (or equivalent "Writes-To" / "Emits" section)** is the authority on who consumes what

### Verification process

For every event that has consumers listed in ESR and/or RR:
1. Extract ESR consumer list (service names)
2. Extract RR consumer list (service names from routing table)
3. If they match → PASS
4. If they differ → trace to OS:
   - Find the emitting service's locked OS document
   - Check §7.2 (or event emission section) for declared consumers
   - OS consumer declaration is the tiebreaker
   - If OS says service X consumes → both ESR and RR must list X
   - If OS does not say service X consumes → neither should list X

### Still flag these as errors regardless of OS:
- Vague/narrative consumer descriptions ("downstream OSes", "all services") — must enumerate concrete services
- Non-service references ("Strategy", "Ops", "Device/Network Layer") — only runtime services per ESR-09
- Missing projection layer annotations where RR routes to projection

---

## Step 5 — RR ↔ Scaffold Routing Parity

For each service in Scaffold:
- Emitted events: routing targets must match RR main routing table
- Consumed events: must match RR Per-Consumer directory
- Event counts: header number must match actual table rows

Check specifically:
- CI_TERMINATED_BY_EXIT consumers (was a recurring issue)
- EXIT_TRIGGER_USER_STATE_CHANGE consumer (must be CLS, not DAS)
- ENFORCEMENT_POSTURE_UPDATED consumers (must include CS + DAS)

---

## Step 6 — Entity Scope Consistency

For every event, verify entity_scope is identical across:
- ESR (authoritative for schema)
- RR (must match ESR)
- Scaffold (must match ESR)
- RA EA-01 (must match ESR)

Known conflict-prone events:
- REMEDIATION_PLAN_SUBMITTED → must be `zone`
- CHANGE_ACKNOWLEDGED → must be `csp`
- SRS_HEALTHY_WINDOW_CONFIRMED → must be `system`

---

## Step 7 — SPR → Scaffold Parameter Propagation

For every parameter in SPR:
- Identify which service owns it
- Verify it appears in that service's Scaffold section parameter bindings

Check specifically for recently added params:
- P188-P189 → CIS (S10)
- P190 → ONB (S14)
- P191, P193-P196 → DAS (S03)

**Rule: Every SPR parameter must appear in Scaffold. Missing = codegen gap.**

---

## Step 8 — Version Cross-References

Verify all docs reference each other's CURRENT versions:

| Document | Must reference |
|----------|---------------|
| ESR "Depends On" + "Extends" | Current RA version |
| RR "Source" header | Current ESR + Scaffold versions |
| Scaffold "Governed by" header | Current RA + ESR + SPR + RR versions |
| Scaffold Appendix C | Current RA + ESR versions |
| Dependency Handoff Register | Current RA + ESR + RR + Scaffold versions |
| Each build spec cover page | Current OS + ESR + SPR + RR + Scaffold versions |

**ZERO-COST FIX RULE:** If a stale version reference is found in a file that is ALREADY being modified in the current changeset, escalate from "non-blocking informational" to **FIX NOW**. The marginal cost of fixing a stale ref in a file you're already editing is zero. Do not leave known-stale refs in files you touched. This prevents the pattern where a file gets partially updated (e.g., Scaffold version bumped on cover page but ESR ref left stale on the next line).

---

## Step 9 — Scaffold Governing OS Versions

For each service in Scaffold, verify "Governing OS" matches the actual OS file on disk.
For each OS doc, verify "Depends On" header references current upstream versions.

---

## Step 10 — Build Spec Truth-Layer Alignment

For ALL build specs (not just modified ones):

### 10a — Cover page checks
- OS version must match actual locked OS on disk
- ESR/SPR/RR/Scaffold versions must be current
- No Invention Declaration must reference correct OS version

### 10b — Emitted event authority check (CRITICAL)
For every event in the build spec §4 (emitted events):
- Event must exist in ESR with THIS SERVICE as the authoritative emitter
- If spec emits an event not in ESR → BLOCKER (invented event)
- If spec emits an event owned by another service → BLOCKER (authority violation)

### 10c — Consumed event authority check (CRITICAL)
For every event in the build spec §5 (consumed events):
- Event must exist in ESR
- THIS SERVICE must be listed as a consumer in ESR (or RR routing table)
- If spec consumes an event where this service is not a registered consumer → BLOCKER (unregistered consumption)

### 10d — Parameter trace
- All parameters referenced in the spec must exist in SPR
- All parameter values must trace to the OS parameter table

---

## No Partial Lock Rule

**This rule is enforced at commit time.**

When running this verification after a batch of changes:
1. Identify all documents that were modified in the current batch
2. For each modified document, identify all downstream documents that SHOULD have been updated
3. If any downstream document was NOT updated → BLOCKER

Example: If RA was amended (new event added) but ESR does not yet have the event → BLOCKER. You cannot commit the RA change alone.

```
Change in OS     → RA + ESR + RR + Scaffold must all be updated
Change in RA     → ESR + RR + Scaffold must all be updated
Change in ESR    → RR + Scaffold must reflect the change
Change in RR     → Scaffold must reflect the change
Change in SPR    → Scaffold must reflect the change
```

**Partial lock = partial truth = governance inversion by omission.**

---

## Step 11 — Document-Internal Consistency (NEW — from Devender's 6-pass audit)

**Each foundation document must agree with ITSELF, not just with other documents.**

### 11a — Stated counts vs actual row counts

For RA §3.6:
- Count actual rows by class (grep `| Fact |`, `| Internal |`, `| Command |`, `| Projection |`, excluding struck-through)
- Verify the class distribution line (e.g., "113 Facts, 3 Internal, 4 Commands, 2 Projections = 122 total") matches actual counts
- Verify "119 canonical + 3 internal = 122" matches: canonical = Facts + Commands + Projections

For RR Summary Statistics:
- Count actual routing table rows (excluding struck-through)
- Verify "Events mapped in this registry: N" matches actual rows
- Verify "Internal-class events: N" matches actual Internal rows present

For Scaffold Appendix C:
- Verify counts echo RA and ESR correctly

**FAIL if any stated count doesn't match its table's actual row count.**

### 11b — Header/footer/version history agreement

For EVERY locked document:
- Title version must match footer version
- Filename version must match title version
- Version history latest entry status must be LOCKED (not DRAFT)
- If document says "Status: LOCKED" in header, version history must agree

**FAIL if header says LOCKED but version history says DRAFT, or filename version ≠ title version.**

### 11c — Bidirectional set comparison (not just intersection)

For Step 2 (Event Sets):
- Check A⊆B (every event in RA is in ESR) **AND** B⊆A (every event in ESR is in RA)
- Check A⊆C (every event in RA is in RR) **AND** C⊆A (every event in RR is in RA)
- Explicitly verify ALL internal events are present in RR (even if they have no routing)
- If RR includes 2 of 3 internal events, the 3rd MUST also be present

**FAIL if any event exists in one registry but not another (direction matters).**

### 11d — Backend Architecture alignment check

The Backend Architecture v2.0 sits outside the governance chain but engineers read it. Check:
- Section 3.2 has a deprecation/redirect note pointing to RA v2.13 S1.1
- Event name examples are either canonical OR marked as illustrative
- Service count and names are either current OR marked as illustrative

**FAIL if Section 3.2 lists services/events without a redirect note to RA.**

---

## Step 12 — Foundation Document Deep Verification (NEW)

**Run this when the change touches RA, ESR, RR, SPR, or Scaffold — not just build specs.**

### 12a — RA S3.3 consumer staleness check

RA S3.3 lists "Primary Consumers" per event. Compare against RR routing table:
- For each event in S3.3, extract consumer list
- Compare against RR consumer list for same event
- If divergent, flag — RR is authoritative per RR-01, but S3.3 creates confusion

**Inform (not block):** List all S3.3 consumer divergences. Recommend S3.3 be annotated as informational.

### 12b — SPR parameter completeness

- Every parameter ID from P1-P196 + RC-01-RC-07 must have a row (or explicit UNUSED/RETIRED annotation)
- Every Tier 1 parameter must have `**CONSTITUTIONAL.**` flag
- Every cross-parameter constraint mentioned in descriptions must have a formal SPR Guard entry
- No parameter may have both "MANDATORY" flag and "TBD" default without explanation

### 12c — Scaffold database schema completeness

Every service scaffold section must have a Database Schema table. Verify:
- All 13 services have the table
- Every table referenced in build spec §3.3 appears in the scaffold section

**FAIL if any service section lacks a Database Schema table.**

---

## Output Format

```
GOVERNANCE CHAIN VERIFICATION REPORT
=====================================

Step 0 (Change Scope):    [list affected docs]
Step 1 (RA Gateway):      PASS / FAIL (n stale refs)
Step 2 (Event Sets):      PASS / FAIL (n set differences)
Step 3 (RA↔ESR):          PASS / FAIL (n mismatches)
Step 4 (Consumers→OS):    PASS / FAIL (n consumer mismatches, traced to OS)
Step 5 (RR↔Scaffold):     PASS / FAIL (n routing mismatches)
Step 6 (Entity Scope):    PASS / FAIL (n scope conflicts)
Step 7 (SPR→Scaffold):    PASS / FAIL (n missing params)
Step 8 (Version Refs):    PASS / FAIL (n stale refs)
Step 9 (Scaffold OS):     PASS / FAIL (n stale OS refs)
Step 10 (Build Specs):    PASS / FAIL (n spec↔ESR mismatches)
Step 11 (Internal):       PASS / FAIL (n document-internal contradictions)
Step 12 (Foundation):     PASS / FAIL (n foundation doc gaps)
Partial Lock Check:       PASS / FAIL (n incomplete propagations)

BLOCKERS: [list any FAIL items with file path and line number]
VERDICT:  CLEAN / BLOCKED
```

If ANY step is FAIL → list every individual issue with file path and line number.
If ALL PASS → print "Governance chain intact. Safe to proceed."

---

## Gate Rules (Prevent Recurrence)

**Gate 1 — RA-first:** No ESR/RR/Scaffold change allowed unless RA is updated first.
**Gate 2 — Registry consistency:** Before any "LOCKED": RA↔ESR, ESR↔RR, RR↔Scaffold parity. Fail → no lock.
**Gate 3 — Parameter propagation:** Every new SPR parameter must appear in Scaffold. Fail → no codegen.
**Gate 4 — Version semantics:** Header = current governing version. History = introduction version. Never mix.
**Gate 5 — No partial lock:** All affected documents in the propagation chain must be updated together. No locking a subset.

---

## Mental Model

```
OS defines intent.       → The locked truth.
RA defines existence.    → Gateway. If RA doesn't have it, it doesn't exist.
ESR defines shape.       → Payload contract. What the event carries.
RR defines flow.         → Routing. Who receives it, how.
Scaffold defines deploy. → Engineering blueprint. What to build.
Build spec defines code. → Codegen input. Translates OS via registries.
SPR defines params.      → Configuration. Runtime-tunable values.

If OS and registries disagree on consumers → OS wins.
If RA is stale → everything downstream is probabilistic.
If any doc is locked without its downstream updated → partial truth.
```
