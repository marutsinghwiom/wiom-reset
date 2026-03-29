# MODULE DESIGN TEMPLATE v1.2

**Status:** LOCKED
**Rule:** Every module must pass this template before any design, spec, or build work begins.
**Principle:** Start from user reality to validate relevance. Arrive at system truth to design correctly.

---

## §0. Start Here (Non-Negotiable)

Before writing anything, answer in this order:

**A. User reality (start here):**

> **"What does the CSP need to know or do that they cannot today?"**

Write this in the CSP's language, not system language.
- Bad: "Custody state is not projected to the app layer"
- Good: "CSP doesn't know which devices are costing them money"

**B. System truth (connect here):**

> **"What system truth is invisible today that must become visible + actionable?"**

This must map directly to the user reality above. If the system truth you're exposing doesn't answer the CSP's question → wrong module.

**C. Breakage test:**

> **"What breaks if this module does not exist?"**

Answer from THREE perspectives:
- For CSP: what goes wrong in their daily work?
- For system: what lifecycle fails to complete?
- For behavior: what wrong behavior emerges? (CSP ignores something, mistrusts system, works around it)

If you cannot answer all three → do not proceed.

---

## §1. Objective (LOCK FIRST)

### 1.1 User need (in CSP's words)

> "________________________"

Write what the CSP would say if asked "what do you wish you could see/do?"
- Bad: "I need custody state visibility with lifecycle progression"
- Good: "मुझे पता नहीं कौन सा device खाली पड़ा है और कितना कट रहा है"

### 1.2 One-line system objective

```
[Actor] can see [system truth] and take [system-recognized action] 
to achieve [system outcome], eliminating [specific failure].
```

**Rules:**
- No screens
- No flows
- No UI language
- No feature words
- Only state + action + outcome + failure eliminated

**Connection test:** Does 1.2 directly answer 1.1? If the system objective doesn't solve the user need → wrong objective.

### 1.3 Expanded objective (optional)

Break into:
- What truth becomes visible
- What actions become possible
- What failure is prevented
- What breaks if this module does not exist

---

## §2. System Truth (Source of Module)

### 2.1 Which OS owns this module?

| Role | OS |
|---|---|
| Primary | ______ |
| Secondary (if any) | ______ |

### 2.2 What truth does this OS produce?

List only facts emitted by OS, not interpretations:

| Truth type | What |
|---|---|
| States | |
| Counters | |
| Classifications | |
| Signals | |
| Derived consequences (if visible) | |

### 2.3 What this OS explicitly does NOT do

(Prevents scope creep)

- Does not: ______
- Does not: ______
- Does not: ______

### 2.4 Events (only what matters for this module)

| Event | Why it matters to this module |
|---|---|
| | |

**Rules:**
- Only list events this module depends on or triggers indirectly
- Do NOT list full ESR
- Do NOT define payloads
- Do NOT duplicate build spec

---

## §3. State Model (Core of Module)

### 3.1 State list (exact)

| State | Meaning (system truth) |
|---|---|
| | |

### 3.2 State → Action mapping

| State | Allowed action | Why |
|---|---|---|
| | | |

**Rules:**
- Only valid transitions
- No advisory actions
- No "nice-to-have" actions

### 3.3 State → Consequence mapping

| State | What happens if no action |
|---|---|
| | |

**This is critical. This is what drives behavior.**

---

## §4. Action Model (Strict)

### 4.1 Allowed actions

| Action | Maps to OS transition |
|---|---|
| | |

### 4.2 Disallowed actions

Explicitly state:
- No: ______
- No: ______
- No: ______

---

## §5. Outcome Model (Cross-OS Effects)

### 5.1 Downstream consequences

| Event | Affects which OS | What changes |
|---|---|---|
| | | |

### 5.2 What module SHOWS vs what it OWNS

| Data type | Owner | This module's role |
|---|---|---|
| | | owns / shows (read-only) |

---

## §6. Failure Modes (Why Module Exists)

List real failures this module prevents:

| Type | Failure |
|---|---|
| Invisible | ______ |
| Delayed | ______ |
| Incorrect | ______ |
| Stuck | ______ |
| Misrouted responsibility | ______ |

---

## §7. Non-Scope (Hard Boundary)

Write this aggressively:

- Not a ______ module
- Does not handle ______
- Does not compute ______
- Does not decide ______

---

## §8. Success Criteria

### System criteria (module is correct if):

- [ ] Truth is always visible
- [ ] No action ambiguity exists
- [ ] No invisible consequence exists
- [ ] Lifecycle always progresses
- [ ] Same input → same outcome

### User criteria (module is useful if):

- [ ] CSP can answer their daily question within 2 seconds of opening this surface
- [ ] CSP never gets surprised by a consequence they couldn't see
- [ ] CSP always knows what to do next (or that nothing is needed)
- [ ] CSP trusts what they see (no stale data without indication)

---

## §9. Design Principle (1 line)

> "________________________"

---

## §10. Derived Layers (DO AFTER ABOVE)

Only after locking §0-§9:
- Screens (Visual Spec)
- API contract
- Copy keys
- UX flows
- Deep-links
- Build spec
- Test suite

---

## CRITICAL RULE

> **Modules are NOT features. Modules are interfaces to state machines.**
> If a module does not expose a state or enable a transition → it should not exist.

---

*Module Design Template v1.2 | March 25, 2026 | LOCKED*
