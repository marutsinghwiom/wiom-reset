# Stage 5 — Stale Reference Sweep

**What it checks:** Are there any version references in active content that don't match current locked versions?
**Tool:** grep across all files for old version strings.
**When to run:** After any version bump. Also as final stage of master audit.
**Time:** ~15 minutes.

---

## Current Locked Versions (update when any bumps)

| Document | Current Version |
|---|---|
| RA | v2.13 |
| ESR | v2.19 |
| RR | v1.10 |
| SPR | v1.17 |
| Scaffold | v2.16 |

---

## Execution: Grep for Stale Versions

Run these commands from repo root (`/Users/wiom/wiom-os-bot/`):

### ESR stale refs
```bash
grep -rn "ESR v2\.1[0-8]\b" context/ --include="*.md" | grep -v learnings | grep -v "Version History\|§14\|§15\|| v[0-9]"
```

### Scaffold stale refs
```bash
grep -rn "Scaffold v2\.1[0-5]\b\|Scaffold v2\.[0-9]\b" context/ --include="*.md" | grep -v learnings | grep -v "Version History\|§14\|§15\|| v[0-9]"
```

### SPR stale refs
```bash
grep -rn "SPR v1\.1[0-6]\b\|SPR v1\.[0-9]\b" context/ --include="*.md" | grep -v learnings | grep -v "Version History\|§14\|§15\|| v[0-9]"
```

### RA stale refs
```bash
grep -rn "RA v2\.1[0-2]\b\|RA v2\.[0-9]\b" context/ --include="*.md" | grep -v learnings | grep -v "Version History\|§14\|§15\|| v[0-9]"
```

### RR stale refs
```bash
grep -rn "RR v1\.[0-9]\b\|Routing Registry v1\.[0-9]\b" context/ --include="*.md" | grep -v learnings | grep -v "Version History\|§14\|§15\|| v[0-9]"
```

### Footer mismatches
```bash
for f in context/os/*/base/*LOCKED*.md context/os/*/build-specs/*APPROVED*.md; do
  TITLE=$(head -1 "$f" | grep -oP 'v\d+\.\d+(\.\d+)?')
  FOOTER=$(tail -1 "$f" | grep -oP 'v\d+\.\d+(\.\d+)?')
  if [ "$TITLE" != "$FOOTER" ] && [ -n "$TITLE" ] && [ -n "$FOOTER" ]; then
    echo "MISMATCH: $(basename $f) — title=$TITLE footer=$FOOTER"
  fi
done
```

---

## Classification of Hits

Every grep hit must be classified as:

| Classification | Action |
|---|---|
| **ACTIVE-STALE** | In live content (payload attestation, boundary prohibition, cross-ref). **Fix immediately.** |
| **HISTORICAL** | In version history / changelog table row (`\| v1.x \| ... \|`). **Leave as-is** — records what was true when that version was written. |
| **FOOTER-MISMATCH** | Footer version disagrees with title version. **Fix immediately.** |

---

## Zero-Cost Fix Rule

If you find a stale ref in a file you're ALREADY editing for another reason, **fix it now**. The marginal cost is zero. Never leave known-stale refs in files you touched.

This rule is encoded in `/amendmenttocode` Step 8 and in `context/learnings/Governance_Learnings_Bible.md`.

---

## Known Acceptable Stale Refs (March 24)

These exist and are deliberately NOT fixed:

| File | Stale ref | Why acceptable |
|---|---|---|
| Version history entries in any spec | Various old ESR/Scaffold/SPR versions | Historical — records truth at time of writing |
| `context/learnings/*.md` | Various old versions in incident descriptions | Historical context |
| OS base docs (SPR v1.2 in CL OS, D&A OS, CC OS) | SPR v1.2 in locked OS text | OS is locked — can't edit without OS amendment |
| Scaffold Conformance Review v1.0 | Scaffold v2.15 | Review was conducted against v2.15 — historical |

---

*Stage 5 of 5 | Master Audit Execution Order*
