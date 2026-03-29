# Stage 2 — Template v2.5 Compliance

**What it checks:** Do all 15 build specs meet the mandatory Template v2.5 structural requirements?
**Tool:** Manual check (grep + read) across all spec files.
**When to run:** After any spec is created or modified. Also as second stage of master audit.
**Time:** ~20 minutes for all 15 specs.

---

## Execution

For EACH of the 15 build specs, verify these 7 items:

### Check 1: No Invention Declaration (MANDATORY)

Search for `## No Invention Declaration` in the file.

**Must have:**
- Section header: `## No Invention Declaration (MANDATORY — Hard Gate)`
- Blockquote declaration text referencing the governing OS name + version
- `**Signed:** {Name} ({Role}) | **Date:** {Date}` — must NOT be blank
- `**Cross-reviewed:** {Name} ({Role}) | **Date:** {Date}`
- `**ENFORCEMENT:** Missing declaration = automatic reject.`

**FAIL if:** Section missing, or signature line is blank (`_______________`).

### Check 2: OS→Spec Trace Table (MANDATORY)

Search for `## OS → Spec Trace Table` in the file.

**Must have:**
- Table with columns: Spec Element | Spec Section | OS Clause Reference | Trace Status
- Every state, event, transition, and key parameter traced to an OS clause
- All rows marked TRACED (or GAP with explicit justification)

**FAIL if:** Section missing, or table has fewer rows than the spec has states + events.

### Check 3: Sign-Off Table (4-column)

Search for `## Sign-Off` in the file.

**Must have 4 columns:** Role | Name | Date | Status
**FAIL if:** Only 3 columns (missing Status), or names are blank.

### Check 4: Template Version Header

Line 4 should say `**Template Version:** v2.5`.
**FAIL if:** Says v2.4 or earlier.

### Check 5: Cover Page Versions Current

Check line 15-17 for:
- `Scaffold version | Scaffold v2.16 (LOCKED)`
- `ESR version | ESR v2.19 (LOCKED)`
- `SPR version | SPR v1.17 (LOCKED)`

**FAIL if:** Any version is stale.

### Check 6: Footer Matches Title

Last line of file (footer) version must match the title version (line 1-2).
**FAIL if:** Footer says v1.2 but title says v1.3.

### Check 7: Gate Conditions Checklist

Search for `Gate conditions` section. Should have checkboxes `[x]` for all items.
**FAIL if:** Checkboxes are unchecked `[ ]` with no explanation.

---

## Quick Execution Command

```bash
for f in context/os/*/build-specs/*APPROVED*.md context/architecture/*/build-specs/*APPROVED*.md; do
  echo "=== $(basename $f) ==="
  grep -c "No Invention Declaration" "$f"
  grep -c "OS → Spec Trace Table" "$f"
  grep "Template Version" "$f" | head -1
  echo ""
done
```

## All 15 Spec Paths

```
context/os/connection-lifecycle/build-specs/CLS_Build_Spec_v1_5_APPROVED.md
context/os/connection-lifecycle/build-specs/RV_Build_Spec_v1_0_APPROVED.md
context/os/demand-allocation/build-specs/DAS_Build_Spec_v1_4_APPROVED.md
context/os/quality/build-specs/QS_Build_Spec_v1_3_APPROVED.md
context/os/enforcement/build-specs/ES_Build_Spec_v1_1_APPROVED.md
context/os/compensation/build-specs/CS_Build_Spec_v1_3_APPROVED.md
context/os/payments/build-specs/PS_Build_Spec_v1_4_APPROVED.md
context/os/exit/build-specs/XS_Build_Spec_v1_2_APPROVED.md
context/os/asset-custody/build-specs/ACS_Build_Spec_v1_1_APPROVED.md
context/os/capability-intervention/build-specs/CIS_Build_Spec_v1_2_APPROVED.md
context/os/support-resolution/build-specs/SRS_Build_Spec_v1_6_APPROVED.md
context/os/capacity-coverage/build-specs/CCS_Build_Spec_v1_4_APPROVED.md
context/os/customer-access-entitlement/build-specs/CAES_Build_Spec_v1_3_APPROVED.md
context/architecture/flow-specs/build-specs/ONB_Build_Spec_v1_1_APPROVED.md
context/architecture/surface-specs/build-specs/CRV_Build_Spec_v1_0_APPROVED.md
```

---

*Stage 2 of 5 | Master Audit Execution Order*
