# Customer Access Entitlement OS v1.0

**Status:** LOCKED
**Lock Date:** March 19, 2026
**Scope:** Resolved customer access state on active connections
**Owned By:** Founder
**Effective:** [Insert Date]
**Cluster:** Customer Operations
**Architecture Reference:** Wiom System Architecture Reference v1.1.4
**Binding Decision:** BDN-SYSTEM-01 — CSP recharge governs connection lifecycle; customer recharge governs customer access entitlement on an active connection.

---

## §1 Objective

Prevent the system from conflating customer access entitlement with connection supply state, so that the question "does this customer have internet right now?" has exactly one authoritative answer that all downstream surfaces consume — and no complaint, captive portal, or app status screen must infer access truth from multiple uncoordinated sources.

### §1.1 Ontological Scope

CAEO owns the **customer-facing resolved access state**, which combines two inputs: (1) entitlement validity (from customer payment truth) and (2) supply availability (from CL OS). CAEO's output is the resolved answer to "does this customer have internet right now?" — not just "does this customer have a valid plan?"

This means CAEO is not a pure entitlement ledger. It is the resolution layer that produces a single access truth from two independent input dimensions. Entitlement validity is one input; supply state is the other; CAEO's state is the resolved output.

### §1.2 Instantiation Scope

CAEO state is instantiated when CL OS enters ACTIVE for a connection (T1). Before connection activation, customer payment truth exists in the payment domain (CUSTOMER_RECHARGE_VALIDATOR) but CAEO has no record. This is deliberate — resolved access state is meaningless without an active connection to enforce it on.

**Consequence:** If customer recharge expires before a connection is ever activated, that is a payment/commercial event, not a CAEO event. CAEO never sees it. Pre-activation entitlement truth is not governed by this OS.

**Consequence:** If payment reversal occurs before activation, CAEO has no record to invalidate. The payment domain handles pre-activation reversals. CAEO governs post-activation access only.

---

## §2 Primitive Mapping

| Primitive | How This OS Implements It |
|---|---|
| **P1 — User Centricity** | Customer-facing resolved access state determines whether a paying customer can use the internet on their active connection. The customer experience of "internet works" or "internet doesn't work" is governed here, not inferred from CL OS supply state alone. |
| **P8 — Transparency & Role-Appropriate Visibility** | This OS provides the truth signal that determines what the customer app shows as service status, what the captive portal renders when access is blocked, and what SR OS receives as classification input. Customer sees access state; customer does not see CSP recharge state, supply internals, or extension computation logic. |
| **P4 — Risk Centralization** | The system absorbs the complexity of dual-recharge truth (CSP + customer) so that no downstream surface must independently determine access eligibility. One OS, one resolved state, one answer. |

**Primitive Rule:** This OS traces to P1, P4, and P8. Without it, P1 is violated (customer experience depends on unresolved ambiguity between two recharge systems) and P8 is violated (no single truth surface exists for customer app rendering).

---

## §3 State Definitions

This OS defines three resolved access states for active connections. Each state represents the combined resolution of entitlement validity and supply availability — not entitlement alone.

### CAEO_STATE_ENABLED

- **Label:** Enabled
- **Definition:** Customer holds valid access entitlement and the underlying connection supply is active. Both inputs satisfied. Internet works.
- **Entry condition:** T1 (initial activation with valid customer recharge), T3 (customer recharges on active connection), or T5a (supply restored while entitlement valid). See §6.
- **Structural properties:**
  - Internet traffic passes normally
  - Customer app shows active service status
  - SR OS receives CAEO state as mandatory classification input (ENABLED signals service-domain complaint context)
  - Captive portal is not active

### CAEO_STATE_BLOCKED

- **Label:** Blocked
- **Definition:** Customer entitlement is invalid — no active recharge covers this connection. Runtime experience is resolved through current CL OS supply state.
- **Entry condition:** T1-edge (activation without valid recharge), T2 (customer recharge expires on active supply), T5b (supply restored but entitlement expired during interruption), or T6 (payment reversal). See §6.
- **Structural properties:**
  - Customer entitlement truth: invalid (no active entitlement, or entitlement end_timestamp <= now)
  - Runtime experience when CL OS = ACTIVE: captive portal enforced — no usable internet, recharge prompt displayed
  - Runtime experience when CL OS = PAUSED: full cut — no captive portal (supply-level cut dominates)
  - Customer app shows "recharge needed" status
  - SR OS receives CAEO state as mandatory classification input (BLOCKED signals recharge-domain complaint context)
  - A BLOCKED customer on an ACTIVE connection does not affect CSP SLA measurement, quality score, or enforcement posture (INV-CAEO-04)

### CAEO_STATE_BLOCKED_BY_SUPPLY

- **Label:** Blocked by Supply
- **Definition:** Connection supply is down (CL OS = PAUSED). This is a resolved access state that incorporates supply unavailability — CAEO does not independently assess supply, but it does resolve the customer-facing access truth that results from supply loss. Customer entitlement validity is preserved and tracked internally; the supply disruption clock is running.
- **Entry condition:** T4 (CL OS transitions to PAUSED). See §6.
- **Structural properties:**
  - Full cut — no internet, no captive portal
  - Customer app shows "service interrupted" status (not "recharge needed")
  - Customer entitlement clock continues to run (entitlement end_timestamp is not paused)
  - Cumulative supply disruption counter increments while in this state
  - If cumulative_supply_disruption >= P_CAEO_EXTENSION_THRESHOLD at entitlement expiry, entitlement is extended (§6, T7)
  - SR OS receives CAEO state as mandatory classification input (BLOCKED_BY_SUPPLY signals supply-domain complaint context)
  - BLOCKED_BY_SUPPLY reflects CL OS supply pause; any resulting Quality OS measurement scope change is governed by CL OS / Quality OS rules, not by CAEO authority. CAEO does not write to Quality OS.

**State count: 3.** Below the 7-state founder review threshold.

---

## §4 Risk / Overlay Dimensions

N/A — this OS has no orthogonal behavioral dimensions. All behavior is governed by primary states. Customer access is binary (entitled or not) modified only by supply availability. No risk tiers, no escalation overlays.

---

## §5 System Lever Inventory

### CAEO_LEVER_ENFORCE_CAPTIVE_PORTAL

- **Description:** Emits access-block intent for the customer's connection. CAEO owns the access decision; technical enforcement (traffic blocking, captive portal rendering on the NetBox device) is executed by the device/network enforcement layer. CAEO does not issue device commands directly.
- **Trigger source:** Transition to CAEO_STATE_BLOCKED while CL OS = ACTIVE.
- **Scope:** Single connection.
- **Reversibility:** Reversed on CUSTOMER_RECHARGE_CONFIRMED (transition to ENABLED via T3).

### CAEO_LEVER_RELEASE_CAPTIVE_PORTAL

- **Description:** Emits access-enable intent for the customer's connection. Technical enforcement layer restores full internet access on the device.
- **Trigger source:** Transition to CAEO_STATE_ENABLED from CAEO_STATE_BLOCKED (T3 or T5a).
- **Scope:** Single connection.
- **Reversibility:** Re-applied on next CUSTOMER_RECHARGE_EXPIRED.

### CAEO_LEVER_EXTEND_ENTITLEMENT

- **Description:** Extends customer entitlement end_timestamp by the cumulative supply disruption duration. Emits CUSTOMER_ENTITLEMENT_EXTENDED event. This is a customer-side access fairness mechanism — it extends the period during which internet access is available. It is not a billing recomputation, refund, credit, or commercial adjustment. No money moves. No invoice changes.
- **Trigger source:** Entitlement expiry evaluation when cumulative_supply_disruption >= P_CAEO_EXTENSION_THRESHOLD (T7).
- **Scope:** Single connection, single entitlement period.
- **Reversibility:** One-time extension per qualifying disruption period. Extension itself is irreversible once applied. New disruptions after extension accrue fresh (INV-CAEO-09).

### CAEO_LEVER_EMIT_ACCESS_STATE

- **Description:** Publishes current CAEO resolved access state to all downstream consumers (customer app, SR OS, Visibility/RMS). Every state transition triggers this.
- **Trigger source:** Any state transition.
- **Scope:** Single connection.
- **Reversibility:** N/A — informational emission.

**Lever count: 4.** Below the 10-lever founder review threshold.

---

## §6 State Transition Logic

### T1: Initial Enablement

| Field | Value |
|-------|-------|
| **From State** | [Entry — CAEO record instantiated at connection activation] |
| **To State** | CAEO_STATE_ENABLED |
| **Trigger** | CL_CONNECTION_ACTIVATED (from CL OS) AND valid customer recharge entitlement exists in payment domain |
| **Condition** | CL OS state = ACTIVE AND customer entitlement end_timestamp > now |
| **Evaluation Window** | Immediate — evaluated at connection activation |
| **Human Role** | None |
| **Irreversibility** | Reversible via T2 (recharge expiry) or T4 (supply loss) |

**T1-edge (activation without entitlement):** If CL_CONNECTION_ACTIVATED fires but no valid customer recharge entitlement exists (customer never recharged, recharge failed, or recharge expired before activation), CAEO instantiates in CAEO_STATE_BLOCKED immediately. The connection is structurally active (CL OS = ACTIVE) but customer has no entitlement, so captive portal is enforced from first moment.

**Instantiation rule:** CAEO record is created at T1 or T1-edge. No CAEO record exists before connection activation. Pre-activation entitlement truth lives in the payment domain and is not CAEO's concern (§1.2).

### T2: Customer Recharge Expiry

| Field | Value |
|-------|-------|
| **From State** | CAEO_STATE_ENABLED |
| **To State** | CAEO_STATE_BLOCKED |
| **Trigger** | CUSTOMER_RECHARGE_EXPIRED (from CUSTOMER_RECHARGE_VALIDATOR) |
| **Condition** | Customer entitlement end_timestamp + P_CAEO_GRACE_WINDOW <= now AND CL OS state = ACTIVE |
| **Evaluation Window** | Immediate — system-triggered at entitlement expiry timestamp + grace window |
| **Human Role** | None |
| **Irreversibility** | Reversible via T3 (new customer recharge) |

**Grace window:** P_CAEO_GRACE_WINDOW (default: 0 seconds) is applied before captive portal activation. When grace > 0, the customer retains internet access for the grace duration after entitlement expiry. If customer recharges during grace window, T3 fires and T2 never completes.

**Extension evaluation at T2:** Before executing T2, CAEO checks: is cumulative_supply_disruption >= P_CAEO_EXTENSION_THRESHOLD? If yes, T7 fires first (entitlement extended), T2 is deferred to new expiry. If no, T2 executes normally.

**Evaluation order at entitlement expiry (locked):**
1. **Extension check first** — evaluate cumulative_supply_disruption against P_CAEO_EXTENSION_THRESHOLD. If threshold met, T7 fires, entitlement end extended, expiry deferred. Stop.
2. **Grace window evaluation second** — if no extension applies, evaluate P_CAEO_GRACE_WINDOW. If grace > 0 and grace window has not elapsed, defer T2 until grace expires. If customer recharges during grace, T3 fires, T2 never completes.
3. **Access block last** — if no extension and grace exhausted (or grace = 0), T2 executes, captive portal activates.

### T3: Customer Recharge Confirmation

| Field | Value |
|-------|-------|
| **From State** | CAEO_STATE_BLOCKED |
| **To State** | CAEO_STATE_ENABLED |
| **Trigger** | CUSTOMER_RECHARGE_CONFIRMED (from CUSTOMER_RECHARGE_VALIDATOR) |
| **Condition** | CL OS state = ACTIVE AND new entitlement end_timestamp > now |
| **Evaluation Window** | Immediate — on event consumption |
| **Human Role** | None |
| **Irreversibility** | Reversible via T2 |

**State reset on new entitlement:** New recharge creates a fresh entitlement period. cumulative_supply_disruption resets to 0 (INV-CAEO-09). Prior entitlement record is closed and archived.

### T4: Supply Loss

| Field | Value |
|-------|-------|
| **From State** | CAEO_STATE_ENABLED or CAEO_STATE_BLOCKED |
| **To State** | CAEO_STATE_BLOCKED_BY_SUPPLY |
| **Trigger** | CL OS transitions to PAUSED (consumes CL_CONNECTION_PAUSED event) |
| **Condition** | CL OS state = PAUSED |
| **Evaluation Window** | Immediate |
| **Human Role** | None |
| **Irreversibility** | Reversible via T5 |

**On entry:** CAEO records:
- `prior_access_state`: the resolved state before supply loss (ENABLED or BLOCKED) — needed for correct restoration
- `supply_disruption_start`: timestamp of entry into BLOCKED_BY_SUPPLY — used for cumulative disruption calculation
- Customer entitlement end_timestamp is NOT modified — clock continues running

### T5a: Supply Restoration -> Enabled

| Field | Value |
|-------|-------|
| **From State** | CAEO_STATE_BLOCKED_BY_SUPPLY |
| **To State** | CAEO_STATE_ENABLED |
| **Trigger** | CL OS transitions to ACTIVE (consumes CL_CONNECTION_ACTIVATED with activation_source = RECHARGE_CONFIRMED) |
| **Condition** | Customer entitlement end_timestamp > now (entitlement still valid) |
| **Evaluation Window** | Immediate — no new customer event required |
| **Human Role** | None |
| **Irreversibility** | Reversible via T2 or T4 |

**On exit from BLOCKED_BY_SUPPLY:** cumulative_supply_disruption += (now - supply_disruption_start). supply_disruption_start reset to null.

### T5b: Supply Restoration -> Blocked

| Field | Value |
|-------|-------|
| **From State** | CAEO_STATE_BLOCKED_BY_SUPPLY |
| **To State** | CAEO_STATE_BLOCKED |
| **Trigger** | CL OS transitions to ACTIVE |
| **Condition** | Customer entitlement end_timestamp <= now (entitlement expired during supply interruption) |
| **Evaluation Window** | Immediate |
| **Human Role** | None |
| **Irreversibility** | Reversible via T3 |

**Extension check at T5b:** Before resolving to BLOCKED, CAEO evaluates extension eligibility. cumulative_supply_disruption += (now - supply_disruption_start) first, then: if cumulative_supply_disruption >= P_CAEO_EXTENSION_THRESHOLD, T7 fires, entitlement extended, and if new end_timestamp > now, resolve to ENABLED instead. If extension still insufficient or below threshold, resolve to BLOCKED.

### T6: Payment Reversal

| Field | Value |
|-------|-------|
| **From State** | CAEO_STATE_ENABLED |
| **To State** | CAEO_STATE_BLOCKED |
| **Trigger** | CUSTOMER_PAYMENT_REVERSED (from CUSTOMER_RECHARGE_VALIDATOR) |
| **Condition** | Reversal invalidates the currently active entitlement AND CL OS state = ACTIVE |
| **Evaluation Window** | Immediate |
| **Human Role** | None |
| **Irreversibility** | Reversible via T3 (new customer recharge) |

### T7: Entitlement Extension

| Field | Value |
|-------|-------|
| **From State** | [Not a state transition — modifies entitlement end_timestamp within current state] |
| **To State** | [Same state — ENABLED remains ENABLED, evaluation defers T2] |
| **Trigger** | Entitlement expiry evaluation (T2 pre-check) or supply restoration evaluation (T5b pre-check) |
| **Condition** | cumulative_supply_disruption >= P_CAEO_EXTENSION_THRESHOLD |
| **Evaluation Window** | Evaluated at two points: (1) when T2 would fire, (2) when T5b would resolve |
| **Human Role** | None |
| **Irreversibility** | Extension once applied is irreversible. After extension, cumulative_supply_disruption resets to 0 and a new accumulation cycle begins for the remaining/extended entitlement period (INV-CAEO-09). |

**Extension computation:**
- new_entitlement_end = current_entitlement_end + cumulative_supply_disruption
- Emit CUSTOMER_ENTITLEMENT_EXTENDED (Fact event)
- Reset cumulative_supply_disruption to 0 after extension applied
- New disruptions after extension accrue fresh toward a potential subsequent extension

**Anti-abuse constraint:** Extension is computed from actual BLOCKED_BY_SUPPLY duration (system-verified CL OS state), not customer-reported downtime. No manual extension path exists.

**Commercial boundary:** Entitlement extension is a customer-side access fairness mechanism. It extends the period during which internet access is available. It is not a billing recomputation, refund, credit, or commercial adjustment. No money moves. No invoice changes. The customer's paid amount remains unchanged; only the access window extends.

### Transition Summary Diagram

```
                       T1 (activation + valid recharge)
                       T1-edge (activation, no recharge -> BLOCKED)
                                |
                      +---- ENABLED ----+
                      |        |        |
                T3    |   T2 / T6      |   T4
             (recharge|  (expiry/      | (supply
              confirm)|   reversal)    |   loss)
                      |        |        |
                      +--- BLOCKED -----+
                               |
                        T4     |     T4
                               |
                     BLOCKED_BY_SUPPLY
                               |
                        T5a    |    T5b
                    (entitled) | (expired)
                               |
                     ENABLED  or  BLOCKED
                    (with T7 extension check
                     at both T2 and T5b)
```

---

## §7 Consequence Mapping

### CAEO_STATE_ENABLED -> CAEO_STATE_BLOCKED (T2, T6)

| Target | Trigger ID | Effect |
|--------|-----------|--------|
| Device/Network Enforcement Layer | CAEO_TRIGGER_BLOCK_ACCESS | Access-block intent emitted. Enforcement layer activates captive portal, blocks internet traffic, displays recharge prompt. CAEO owns the decision; enforcement layer owns device execution. |
| Visibility OS / RMS | CAEO_ACCESS_STATE_CHANGED | Customer app status shows "recharge needed." |
| SR OS (SRS) | CAEO_ACCESS_STATE_CHANGED | SR OS receives CAEO state (BLOCKED) as mandatory classification input. SR OS classification engine retains authority to determine final complaint category based on complaint content, customer-reported symptoms, and other signals. |

### CAEO_STATE_BLOCKED -> CAEO_STATE_ENABLED (T3, T5a)

| Target | Trigger ID | Effect |
|--------|-----------|--------|
| Device/Network Enforcement Layer | CAEO_TRIGGER_ENABLE_ACCESS | Access-enable intent emitted. Enforcement layer deactivates captive portal, restores full internet. |
| Visibility OS / RMS | CAEO_ACCESS_STATE_CHANGED | Customer app status shows active service. |
| SR OS (SRS) | CAEO_ACCESS_STATE_CHANGED | SR OS receives CAEO state (ENABLED) as mandatory classification input. |

### Any State -> CAEO_STATE_BLOCKED_BY_SUPPLY (T4)

| Target | Trigger ID | Effect |
|--------|-----------|--------|
| Visibility OS / RMS | CAEO_ACCESS_STATE_CHANGED | Customer app status shows "service interrupted." |
| SR OS (SRS) | CAEO_ACCESS_STATE_CHANGED | SR OS receives CAEO state (BLOCKED_BY_SUPPLY) as mandatory classification input. |

### Entitlement Extended (T7)

| Target | Trigger ID | Effect |
|--------|-----------|--------|
| Visibility OS / RMS | CUSTOMER_ENTITLEMENT_EXTENDED | Customer app shows updated plan end date. |

### No Outbound Consequences To:

- **CL OS** — CAEO never writes to supply truth. Unidirectional dependency only.
- **Compensation OS** — Customer recharge does not affect CSP entitlement or payout.
- **Quality OS** — CAEO does not write to Quality OS. Any Quality measurement scope changes resulting from CL OS PAUSED state are governed by CL OS / Quality OS interface rules, not by CAEO.

---

## §8 Cross-OS Interfaces

### Reads-From Contract

```
--- READS-FROM ---
SOURCE:            CL OS v1.1
STATE/EVENT ID:    CL_CONNECTION_ACTIVATED (Fact)
USED FOR:          CAEO record instantiation + initial resolved state determination (T1 / T1-edge)
DEPENDENCY TYPE:   Trigger

SOURCE:            CL OS v1.1
STATE/EVENT ID:    CL_CONNECTION_PAUSED (Fact)
USED FOR:          Supply loss detection — triggers T4 (any -> BLOCKED_BY_SUPPLY)
DEPENDENCY TYPE:   Trigger

SOURCE:            CL OS v1.1
STATE/EVENT ID:    CL_CONNECTION_ACTIVATED (activation_source = RECHARGE_CONFIRMED)
USED FOR:          Supply restoration detection — triggers T5a/T5b
DEPENDENCY TYPE:   Trigger

SOURCE:            CUSTOMER_RECHARGE_VALIDATOR (named system surface)
STATE/EVENT ID:    CUSTOMER_RECHARGE_CONFIRMED (Fact)
USED FOR:          Customer entitlement creation — triggers T3 (BLOCKED -> ENABLED)
DEPENDENCY TYPE:   Trigger

SOURCE:            CUSTOMER_RECHARGE_VALIDATOR (named system surface)
STATE/EVENT ID:    CUSTOMER_RECHARGE_EXPIRED (Fact)
USED FOR:          Customer entitlement expiry — triggers T2 (ENABLED -> BLOCKED)
DEPENDENCY TYPE:   Trigger

SOURCE:            CUSTOMER_RECHARGE_VALIDATOR (named system surface)
STATE/EVENT ID:    CUSTOMER_PAYMENT_REVERSED (Fact)
USED FOR:          Entitlement invalidation — triggers T6 (ENABLED -> BLOCKED)
DEPENDENCY TYPE:   Trigger
```

### Writes-To Contract

```
--- WRITES-TO ---
TARGET:            SR OS v1.0 (SRS)
TRIGGER ID:        CAEO_ACCESS_STATE_CHANGED
TRIGGERED BY:      Any CAEO state transition
EFFECT:            SR OS receives CAEO resolved access state as mandatory classification
                   input. CAEO state informs but does not solely determine complaint
                   classification. SR OS classification engine retains authority to
                   determine final category based on complaint content, customer-reported
                   symptoms, and other signals.

TARGET:            Visibility OS v1.2 (RMS)
TRIGGER ID:        CAEO_ACCESS_STATE_CHANGED
TRIGGERED BY:      Any CAEO state transition
EFFECT:            Customer app renders correct service status and captive portal state

TARGET:            Visibility OS v1.2 (RMS)
TRIGGER ID:        CUSTOMER_ENTITLEMENT_EXTENDED
TRIGGERED BY:      T7 (extension applied)
EFFECT:            Customer app shows updated plan end date
```

### Interface Dependency Note

CUSTOMER_RECHARGE_VALIDATOR is a new named system surface (parallel to RECHARGE_VALIDATOR). It has no state store. It bridges the payment gateway into the canonical event bus.

**Architectural rationale:** CUSTOMER_RECHARGE_VALIDATOR exists because Payment & Settlement OS v1.4 (PS) governs CSP-side settlement money only and does not own customer recharge truth — customer payment receipt, entitlement timestamps, or customer-side reversals. No existing service in the RA has authority over customer payment events. A dedicated canonicalization surface is the minimum viable upstream for CAEO without creating a full Customer Billing Service prematurely.

**Canonicalization-only constraint:** CUSTOMER_RECHARGE_VALIDATOR performs format validation and canonical event emission only. It does not compute entitlement timestamps, plan durations, or reversal eligibility. Those are payment gateway truths passed through, not computed. If business logic beyond canonicalization is ever needed, a full Customer Billing Service must be created — the validator surface must not absorb business logic incrementally.

Its sole authority is to emit CUSTOMER_RECHARGE_CONFIRMED, CUSTOMER_RECHARGE_EXPIRED, and CUSTOMER_PAYMENT_REVERSED. Any expansion of event authority requires a formal amendment.

**Open item (OI-CAEO-01):** CUSTOMER_RECHARGE_VALIDATOR spec must be produced before CAEO can enter build. This is a blocking dependency. **RESOLVED:** CRV-SPEC-01 v1.0 produced and locked concurrently.

---

## §9 Invariants

### INV-CAEO-01: Single Access Authority

CAEO is the sole authority for the resolved customer access state: "does this customer have internet right now?" No other OS, service, or surface may independently compute customer access eligibility. All downstream surfaces (customer app, captive portal, SR OS, Visibility/RMS) consume CAEO state — they do not derive it.

**Anchor:** P1 (User Centricity) — customer experience must have one authoritative source.

### INV-CAEO-02: Supply Truth Independence

CAEO never writes to CL OS. The dependency is strictly unidirectional: CL OS -> CAEO. CAEO reads supply state; it does not influence supply state. Customer recharge events, customer entitlement, and customer access state have zero effect on connection lifecycle.

**Anchor:** BDN-SYSTEM-01 — CSP recharge and customer recharge are architecturally separate governed domains.

### INV-CAEO-03: Terminological Separation

All customer recharge events use the `CUSTOMER_RECHARGE_` or `CUSTOMER_PAYMENT_` prefix. The existing `RECHARGE_EXPIRED` and `RECHARGE_CONFIRMED` events (no prefix) remain exclusively CSP recharge events emitted by RECHARGE_VALIDATOR. No event in the system may use ambiguous recharge terminology that conflates the two domains.

**Anchor:** BDN-SYSTEM-01.

### INV-CAEO-04: No CSP SLA Contamination

A BLOCKED customer on an ACTIVE connection does not affect the CSP's SLA measurement, quality score, or enforcement posture. Customer recharge failure is not a CSP quality failure. CAEO does not write to Quality OS. Any Quality measurement scope changes resulting from supply state (CL OS PAUSED) are governed by CL OS / Quality OS interface rules, not by CAEO.

**Anchor:** P4 (Risk Centralization) — CSP risk is assessed on CSP-controllable factors only.

### INV-CAEO-05: No CSP Compensation Impact

Customer recharge events do not affect CSP entitlement, CONNECTION_ENTITLEMENT credit, bonus tiers, or settlement amounts. CSP economics are governed entirely by CSP recharge (Compensation OS v1.8). Customer money and CSP money are structurally separate.

**Anchor:** Compensation OS v1.8 — CONNECTION_ENTITLEMENT triggered by verified 30-day CSP recharge only.

### INV-CAEO-06: Entitlement Preservation Through Supply Interruption

Customer entitlement validity is preserved through supply interruptions. When CL OS = PAUSED, the customer's entitlement end_timestamp is not erased or invalidated. On supply restoration, CAEO evaluates the preserved entitlement to determine resolved access state. If entitlement is still valid, the state resolves to ENABLED. If entitlement expired during interruption, the state resolves to BLOCKED (with extension check per INV-CAEO-07).

**Anchor:** P1 (User Centricity) — customer paid for a service period; supply failure is not customer's fault.

### INV-CAEO-07: Extension from Verified Disruption Only

Entitlement extension (T7) is computed exclusively from system-verified BLOCKED_BY_SUPPLY duration — actual CL OS PAUSED time, not customer-reported downtime. No manual extension path exists. No ops override can grant extension. Extension is deterministic: if cumulative_supply_disruption >= P_CAEO_EXTENSION_THRESHOLD, extend by disruption duration. No discretion.

**Anchor:** P4 (Risk Centralization) + Automation Framework §5.2 — system executes, no human in the loop.

### INV-CAEO-08: Dual Truth, Single Experience

Customer access requires both truths to be satisfied: (1) supply active (CL OS = ACTIVE) AND (2) entitlement valid (CAEO = ENABLED). Neither truth alone grants internet access. Runtime experience precedence: supply-level cut dominates when CL OS = PAUSED (no captive portal — full cut). Captive portal appears only when supply is active but entitlement is missing.

**Anchor:** BDN-SYSTEM-01 truth table.

### INV-CAEO-09: Post-Extension Disruption Reset

After entitlement extension is applied (T7), cumulative_supply_disruption resets to 0. A new disruption accumulation cycle begins for the remaining (extended) entitlement period. Each subsequent extension is independently evaluated against P_CAEO_EXTENSION_THRESHOLD. No limit on extension count per entitlement period — each qualifying disruption accumulation triggers its own extension. Similarly, when a new recharge creates a fresh entitlement period (T3), cumulative_supply_disruption resets to 0.

**Accumulation boundary:** Each extension applies only to verified disruption accumulated across distinct BLOCKED_BY_SUPPLY intervals since the last reset (extension application or new recharge). A BLOCKED_BY_SUPPLY interval is defined as one continuous period from T4 entry to T5a/T5b exit. Multiple intervals accumulate additively within one accumulation cycle.

**Anchor:** P1 (User Centricity) — repeated supply failures should not exhaust a one-time fairness budget.

### INV-CAEO-10: Extension Is Access Fairness, Not Billing

Entitlement extension is a customer-side access fairness mechanism. It extends the period during which internet access is available. It is not a billing recomputation, refund, credit, or commercial adjustment. No money moves. No invoice changes. The customer's paid amount remains unchanged; only the access window extends. No downstream system may treat CUSTOMER_ENTITLEMENT_EXTENDED as a financial event.

**Anchor:** BDN-SYSTEM-01 — customer recharge governs access entitlement, not commercial recomputation.

### INV-CAEO-11: Concurrency Resolution Rule

When simultaneous or near-simultaneous events arrive (e.g., CUSTOMER_RECHARGE_EXPIRED and CL_CONNECTION_PAUSED in the same processing window), CAEO resolves final state using current CL OS supply truth after applying the full concurrent event set — not raw event arrival order. Specifically: when CL OS state is PAUSED, resolved access state is BLOCKED_BY_SUPPLY regardless of entitlement status. CAEO must read authoritative CL OS state at resolution time, not assume state from the triggering event alone.

**Anchor:** INV-CAEO-08 (Dual Truth, Single Experience) — resolved state depends on both inputs evaluated together, not sequentially.

### INV-CAEO-12: Idempotency and Replay Safety

CAEO state transitions are idempotent. Resolved access state can be recomputed from two authoritative inputs: (1) current entitlement validity (entitlement end_timestamp vs. now) and (2) current CL OS supply state. Duplicate or replayed events that do not change either authoritative input produce no state transition. This is consistent with ESR EC-01 (Fact events are safe to replay for state reconstruction). CAEO must never derive state from event arrival order alone — it must always resolve from current authoritative truth.

**Anchor:** ESR EC-01 + SS-03 (state stores reconstructible from Event Log replay).

---

## §10 Message Block Hooks

This OS is customer-facing, not CSP-facing. CSPs do not receive state change communications from CAEO — CSP recharge state and customer recharge state are structurally separate, and CSP has no action to take on customer access state.

| State | Customer Communication Required? | Surface |
|---|---|---|
| CAEO_STATE_ENABLED | Yes — implicit (internet works, app shows active status) | Customer app |
| CAEO_STATE_BLOCKED | Yes — captive portal with recharge prompt + customer app "recharge needed" | Captive portal + customer app |
| CAEO_STATE_BLOCKED_BY_SUPPLY | Yes — customer app "service interrupted" | Customer app |
| CUSTOMER_ENTITLEMENT_EXTENDED | Yes — customer app shows updated plan end date | Customer app |

**PCA applicability:** PCA governs CSP-facing communication. Customer-facing communication copy (captive portal text, app status labels) is governed by product and customer communication standards, not PCA. However, the principle of role-appropriate visibility (P8) applies: customer sees access state and plan dates; customer does not see CSP recharge state, supply internals, disruption computation, or extension threshold logic.

**Customer communication language:** Hindi-primary. Budget Android devices. Copy must pass the "Jitne din recharge, utne din Net" comprehension standard.

---

## §11 Partner-Facing Policy Surface

N/A — this OS does not generate CSP-visible communication or CSP-facing policy. CSPs are not informed of individual customer access states. CSP recharge and customer recharge are separate domains. CSP operational surface area is governed by Visibility OS v1.2 and CL OS v1.1.

If future product requirements surface CSP visibility into customer recharge patterns (e.g., for retention purposes), this section will be amended. Until then: strict separation.

---

## §12 Non-Goals

This OS does NOT:

- **Define connection lifecycle** — CL OS v1.1 authority. CAEO reads CL OS state but never writes to it.
- **Define CSP recharge validation** — RECHARGE_VALIDATOR authority. CAEO has no visibility into or authority over CSP recharge events.
- **Define CSP economics** — Compensation OS v1.8 authority. Customer recharge has zero effect on CSP payout.
- **Define SLA measurement or scope** — Quality OS v1.8 authority. CAEO does not write to Quality OS and does not assert measurement scope changes. Any Quality scope effects from supply state changes are CL OS / Quality OS business.
- **Define complaint classification logic** — SR OS v1.0 authority. CAEO provides resolved access state as a mandatory classification input; SR OS retains sole authority over final complaint categorization.
- **Define device management** — Asset Custody OS v1.4 authority. Captive portal enforcement is a device-level action triggered by CAEO, but device state management is ACS territory.
- **Define customer billing or payment processing** — CUSTOMER_RECHARGE_VALIDATOR / payment gateway authority. CAEO consumes payment truth; it does not validate money or compute entitlement timestamps.
- **Define customer pricing, plan structure, or plan duration** — Product and commercial authority. CAEO receives entitlement end_timestamps from upstream; it does not compute plan math.
- **Define captive portal content or UX** — Product authority. CAEO triggers captive portal activation/deactivation; portal content is a product decision.
- **Govern pre-activation entitlement** — Before CL OS ACTIVE, customer payment truth exists in the payment domain. CAEO has no record and no authority over pre-activation entitlement events (§1.2).

---

## §13 Trade-offs Accepted

### Trade-off 1: Entitlement Clock Runs During Supply Interruption (Mitigated by Extension)

| Dimension | Value |
|-----------|-------|
| **Trade-off** | Simplicity of entitlement clock vs. real-time clock pause during supply outage |
| **We Choose** | Simple running clock with post-hoc extension. Entitlement end_timestamp is never modified in real-time during supply outage. Extension is evaluated at expiry or supply restoration. |
| **We Give Up** | Perfect real-time fairness — there is a window during BLOCKED_BY_SUPPLY where the customer's displayed plan end date has not yet been adjusted. |
| **Why Acceptable** | Real-time clock pause requires bidirectional CAEO <-> CL OS coupling and creates complex edge cases (multiple pause/resume cycles, partial seconds). Post-hoc extension achieves the same economic outcome with unidirectional dependency. Extension evaluation at two deterministic points (T2 pre-check and T5b pre-check) covers all scenarios. |
| **Guardrail Metric** | % of entitled customers who experience BLOCKED_BY_SUPPLY for more than P_CAEO_EXTENSION_THRESHOLD duration and do not receive extension before their displayed plan end date. Target: 0%. |
| **Flip Trigger** | If UX confusion from delayed extension display causes measurable customer trust erosion (support tickets about "wrong end date" > 5% of BLOCKED_BY_SUPPLY cases), reconsider real-time clock pause. |

### Trade-off 2: No Grace Period by Default

| Dimension | Value |
|-----------|-------|
| **Trade-off** | Immediate enforcement vs. customer breathing room at recharge expiry |
| **We Choose** | Immediate enforcement (P_CAEO_GRACE_WINDOW = 0). Captive portal snaps on at exact expiry timestamp. |
| **We Give Up** | Soft landing for customers — particularly low-value plan users who may be seconds away from recharging. |
| **Why Acceptable** | Grace window is a parameter (Operational tier). Can be tuned to 5 minutes, 1 hour, etc. without OS amendment. Starting at 0 gives clean measurement of natural recharge behavior. Grace can be introduced once recharge-to-block latency data exists. |
| **Guardrail Metric** | % of customers who recharge within 5 minutes of captive portal activation. If > 30%, grace window should be introduced. |
| **Flip Trigger** | If immediate enforcement causes measurable drop in recharge conversion (customers see captive portal and churn instead of recharging), introduce grace window via parameter change. |

### Trade-off 3: Supply Precedence in Runtime Experience

| Dimension | Value |
|-----------|-------|
| **Trade-off** | Dual-truth specificity vs. customer comprehension |
| **We Choose** | When both supply and entitlement are down, customer sees supply-level messaging ("service interrupted"), not recharge-level messaging ("recharge needed"). Supply dominates runtime experience. |
| **We Give Up** | Accuracy — the customer also needs to recharge, but the app doesn't show that while supply is down. |
| **Why Acceptable** | Showing "recharge needed" when the customer can't use internet anyway (supply is down) creates false urgency. Customer recharges, still can't use internet (supply still down), loses trust. Better to show supply interruption, let supply restore, then show recharge prompt if applicable. |
| **Guardrail Metric** | % of customers who recharge during BLOCKED_BY_SUPPLY and then experience BLOCKED immediately on supply restoration because entitlement was actually valid — this should be 0% (if they recharged during supply outage, their entitlement is fresh and valid). |
| **Flip Trigger** | If customers request to recharge during supply interruption and the system cannot handle this gracefully, reconsider dual-message display. |

### Trade-off 4: Extension Threshold Filters Small Disruptions

| Dimension | Value |
|-----------|-------|
| **Trade-off** | Fairness (every second of disruption compensated) vs. operational noise filtering |
| **We Choose** | Absolute time threshold (P_CAEO_EXTENSION_THRESHOLD, default: 30 minutes). Disruptions below threshold do not trigger extension. |
| **We Give Up** | Compensation for brief disruptions (router restarts, momentary CSP recharge gaps). |
| **Why Acceptable** | Sub-30-minute disruptions are operational noise — router reboots, brief connectivity blips. Extending entitlements for every 10-second interruption creates system churn with negligible customer value. Threshold is Operational tier — tunable without amendment. |
| **Guardrail Metric** | Distribution of supply disruption durations. If > 20% of disruptions fall in the 20-30 minute band (just missing threshold), threshold is too high. |
| **Flip Trigger** | If customer complaints about uncompensated disruptions exceed 5% of total BLOCKED_BY_SUPPLY incidents, lower threshold. |

### Trade-off 5: CAEO Resolves Access, Not Just Entitlement

| Dimension | Value |
|-----------|-------|
| **Trade-off** | Pure entitlement ledger (only tracks "is this plan valid?") vs. resolved access state (combines entitlement + supply into single output) |
| **We Choose** | Resolved access state. CAEO's output answers "does this customer have internet right now?" — not just "does this customer have a valid plan?" BLOCKED_BY_SUPPLY is a resolved state, not an entitlement state. |
| **We Give Up** | Ontological purity — CAEO is not a single-concern OS. It combines two inputs into one output. |
| **Why Acceptable** | Every downstream consumer (customer app, captive portal, SR OS) needs the resolved answer, not the raw entitlement truth. If CAEO only tracked entitlement, every consumer would need to independently resolve supply x entitlement — recreating the conflation problem this OS exists to solve. |
| **Guardrail Metric** | Number of downstream surfaces that independently check CL OS state in addition to CAEO state. Target: 0 (all should consume CAEO as the single resolved truth). |
| **Flip Trigger** | If CAEO's dual-input resolution creates coupling problems that make CL OS changes require CAEO amendments, reconsider splitting into pure entitlement OS + separate resolution layer. |

---

## Automation Framework Declaration

This OS must function without founder intervention in Autonomous Mode. If the OS cannot operate without the founder for 30 days, it is not complete.

**Calibration Mode:** First 2 evaluation cycles after OS goes live. Parameters P_CAEO_GRACE_WINDOW and P_CAEO_EXTENSION_THRESHOLD are tunable during calibration. State machine structure is not.

**Autonomous Mode:** All transitions are system-triggered. No human approves access state changes. No ops override can grant or revoke customer access. Extension is deterministic. Captive portal enforcement is deterministic.

---

## Appendix A: Proposed ESR Amendment (v2.7 candidate)

**Note:** All event numbers, counts, and registry entries in this appendix are proposals. Final numbers assigned at lock-time merge with current ESR state. This appendix does not take effect until separately approved as an ESR amendment.

### New Named System Surface (proposed)

**CUSTOMER_RECHARGE_VALIDATOR** — Named system surface, not a service. No state store. Bridges payment gateway into canonical event bus. Parallel to RECHARGE_VALIDATOR (which handles CSP recharge).

**Canonicalization-only constraint:** Performs format validation and canonical event emission only. Does not compute entitlement timestamps, plan durations, or reversal eligibility. Those are payment gateway truths passed through, not computed.

Authority limited to the three events below. Any expansion requires formal amendment.

### Proposed New Events

| # | Event Name | Authoritative Emitter | Class | Description | Entity Scope |
|---|---|---|---|---|---|
| TBD | CUSTOMER_RECHARGE_CONFIRMED | CUSTOMER_RECHARGE_VALIDATOR | Fact | Customer payment confirmed, entitlement period created | connection |
| TBD | CUSTOMER_RECHARGE_EXPIRED | CUSTOMER_RECHARGE_VALIDATOR | Fact | Customer entitlement period expired without renewal | connection |
| TBD | CUSTOMER_PAYMENT_REVERSED | CUSTOMER_RECHARGE_VALIDATOR | Fact | Payment reversal invalidating active entitlement | connection |
| TBD | CAEO_ACCESS_STATE_CHANGED | CAES | Fact | Customer resolved access state transition recorded | connection |
| TBD | CUSTOMER_ENTITLEMENT_EXTENDED | CAES | Fact | Entitlement end_timestamp extended due to supply disruption (access fairness, not billing) | connection |

**Proposed canonical event count change:** +5 events. Final count confirmed at ESR amendment lock.

### Event Payloads

**CUSTOMER_RECHARGE_CONFIRMED**
```
{
  connection_id:        UUID      (required)
  customer_id:          UUID      (required)
  plan_id:              string    (required)
  amount_paid:          decimal   (required)
  entitlement_start:    timestamp (required)
  entitlement_end:      timestamp (required)
  payment_reference_id: string    (required)
  source_service:       "CUSTOMER_RECHARGE_VALIDATOR"
  timestamp:            ISO 8601
}
```

**CUSTOMER_RECHARGE_EXPIRED**
```
{
  connection_id:        UUID      (required)
  customer_id:          UUID      (required)
  entitlement_end:      timestamp (required — the expired entitlement's original end)
  source_service:       "CUSTOMER_RECHARGE_VALIDATOR"
  timestamp:            ISO 8601
}
```

**CUSTOMER_PAYMENT_REVERSED**
```
{
  connection_id:        UUID      (required)
  customer_id:          UUID      (required)
  payment_reference_id: string    (required — the reversed payment)
  reversal_reason:      enum      (required — GATEWAY_REVERSAL, FRAUD_DETECTED, CHARGEBACK)
  source_service:       "CUSTOMER_RECHARGE_VALIDATOR"
  timestamp:            ISO 8601
}
```

**CAEO_ACCESS_STATE_CHANGED**
```
{
  connection_id:           UUID      (required)
  customer_id:             UUID      (required)
  previous_state:          enum      (required — ENABLED, BLOCKED, BLOCKED_BY_SUPPLY)
  new_state:               enum      (required — ENABLED, BLOCKED, BLOCKED_BY_SUPPLY)
  transition_id:           string    (required — T1, T1-edge, T2, T3, T4, T5a, T5b, T6)
  trigger_event:           string    (required — the upstream event that caused this transition)
  entitlement_end:         timestamp (nullable — null if no active entitlement)
  supply_state:            enum      (required — ACTIVE, PAUSED — CL OS state at time of transition)
  source_service:          "CAES"
  timestamp:               ISO 8601
}
```

**CUSTOMER_ENTITLEMENT_EXTENDED**
```
{
  connection_id:                    UUID      (required)
  customer_id:                      UUID      (required)
  original_entitlement_end:         timestamp (required)
  extended_entitlement_end:         timestamp (required)
  cumulative_supply_disruption_sec: integer   (required)
  extension_threshold_sec:          integer   (required — P_CAEO_EXTENSION_THRESHOLD value at time of extension)
  source_service:                   "CAES"
  timestamp:                        ISO 8601
}
```

---

## Appendix B: Proposed SPR Amendment (v1.8 candidate)

**Note:** P-number assignments are provisional. Final numbers confirmed at lock-time merge with current SPR state.

| P# | Parameter | OS | Tier | Default | Range | Description |
|---|---|---|---|---|---|---|
| TBD | P_CAEO_GRACE_WINDOW | CAEO v1.0 | Operational | 0 seconds | 0-3600 seconds | Duration after entitlement expiry before captive portal activates. 0 = immediate enforcement. |
| TBD | P_CAEO_EXTENSION_THRESHOLD | CAEO v1.0 | Operational | 1800 seconds (30 min) | 60-86400 seconds | Minimum cumulative supply disruption duration to trigger entitlement extension. Below this threshold, no extension is granted. |

**Proposed parameter count change:** +2 parameters. Final count confirmed at SPR amendment lock.

---

## Appendix C: Proposed RA Amendment (v2.7 candidate)

**Note:** Service numbers and counts are provisional. Final numbers confirmed at lock-time merge with current RA state.

### Proposed New Service

| Service | Implements | State Domain | Wave |
|---|---|---|---|
| Customer Access Entitlement Service (CAES) | CAEO v1.0 | Resolved customer access state per connection (3 states, 8 transitions incl. T1-edge) | [Assign at build planning] |

### Proposed New Named System Surface

| Surface | Authority | Events | Constraint |
|---|---|---|---|
| CUSTOMER_RECHARGE_VALIDATOR | Customer payment truth -> canonical events | CUSTOMER_RECHARGE_CONFIRMED, CUSTOMER_RECHARGE_EXPIRED, CUSTOMER_PAYMENT_REVERSED | Canonicalization-only — no business logic beyond format validation and event emission |

### Proposed New State Store

| Service | State Store | Primary Key | State Domain |
|---|---|---|---|
| CAES | CustomerAccessStateStore | connection_id | Resolved access state (ENABLED/BLOCKED/BLOCKED_BY_SUPPLY), entitlement timestamps, cumulative disruption tracking |

**Proposed count changes:** +1 service (CAES), +1 named system surface (CUSTOMER_RECHARGE_VALIDATOR). Final counts confirmed at RA amendment lock.

---

## Appendix D: Open Items

| ID | Description | Owner | Blocking? |
|---|---|---|---|
| OI-CAEO-01 | ~~CUSTOMER_RECHARGE_VALIDATOR spec~~ **RESOLVED:** CRV-SPEC-01 v1.0 produced and locked concurrently. Defines payment gateway bridge, canonicalization rules, expiry mechanism, event emission logic. | SD / Founder | Resolved |
| OI-CAEO-02 | SR OS v1.0 amendment — add CAEO_ACCESS_STATE_CHANGED as reads-from dependency (mandatory classification input, not sole classifier). SR OS classification engine authority over final categorization must be preserved in amendment wording. | Founder | Yes — blocks SR OS integration |
| OI-CAEO-03 | Visibility OS v1.2 amendment — add CAEO_ACCESS_STATE_CHANGED and CUSTOMER_ENTITLEMENT_EXTENDED as consumer events for customer app rendering. | Founder | Yes — blocks customer app |
| OI-CAEO-04 | Captive portal enforcement mechanism — CAEO emits access intent (CAEO_TRIGGER_BLOCK_ACCESS / CAEO_TRIGGER_ENABLE_ACCESS); a device/network enforcement layer must execute the actual traffic blocking and captive portal rendering on the NetBox. Define this layer — may be an ACS extension, a separate enforcement surface, or a device management spec. CAEO must not issue device commands directly. | SD / Tech | Yes — blocks core lever |
| OI-CAEO-05 | Customer app status rendering spec — define the exact UI states, Hindi copy, and transitions that correspond to CAEO resolved access states. Product decision, not OS decision. | Product | No — non-blocking for OS lock |
| OI-CAEO-06 | Navigation Guide update — add CAEO for customer access questions. CL OS v1.1 no amendment needed. | Founder | No |
| OI-CAEO-07 | Quality OS v1.8 — confirm that CL OS PAUSED connections (which cause CAEO BLOCKED_BY_SUPPLY) are handled correctly in Quality measurement scope. This is a CL/Quality interface question, not a CAEO authority question. | Founder | No — clarification only |

---

## Appendix E: Consultant Review Resolution Log

### Round 1 (r1)

| # | Consultant Finding | Resolution in r1 | Section(s) Changed |
|---|---|---|---|
| 1 | Validation ownership — CUSTOMER_RECHARGE_VALIDATOR creates shadow authority | Kept as canonicalization-only bridge. Added explicit constraint: no business logic beyond format validation and event emission. | §8, Appendix A, Appendix C |
| 2 | BLOCKED_BY_SUPPLY ontology — entitlement vs. resolved access state | Added §1.1 (Ontological Scope): CAEO owns resolved customer access state, not just entitlement validity. Trade-off 5 added. | §1.1, §3 preamble, §13 |
| 3 | T1 instantiation timing — when is CAEO record created | Added §1.2 (Instantiation Scope): CAEO instantiated on CL ACTIVE only. Pre-activation entitlement is payment domain. T1-edge explicitly named. | §1.2, §6 T1, §12 |
| 4 | Repeated disruption — missing post-extension reset rule | Added INV-CAEO-09: Post-Extension Disruption Reset. Explicit rule for accumulation cycle reset. | §9 |
| 5 | SR classification too strong — CAEO should not overdetermine | Downgraded from "classifier" to "mandatory classification input." SR OS retains final authority. | §3, §7, §8, §12 |
| 6 | Quality suspension overreach — CAEO asserting Quality scope | Removed all Quality measurement assertions. CAEO now defers to CL/Quality interface. | §3 (BLOCKED_BY_SUPPLY), §7, §9 (INV-CAEO-04), §12 |
| 7 | Extension economically under-specified — access vs. billing | Added INV-CAEO-10: Extension Is Access Fairness, Not Billing. Commercial boundary explicit in T7 and lever description. | §5, §6 T7, §9 |
| 8 | Registry counts too definitive for draft | All appendices reworded as "Proposed" amendments. Event numbers = TBD. Parameter numbers = TBD. Counts = provisional. | Appendix A, B, C headers + footers |

### Round 2 (r2)

| # | Consultant Finding | Resolution in r2 | Section(s) Changed |
|---|---|---|---|
| 1 | Add explicit rationale for CUSTOMER_RECHARGE_VALIDATOR | Added architectural rationale: PS governs CSP-side settlement only, no existing service owns customer recharge truth. | §8 (Interface Dependency Note) |
| 2 | Tighten BLOCKED state definition — separate entitlement truth from runtime | BLOCKED now defined as "customer entitlement invalid" with runtime experience as separate property resolved through CL state. | §3 (CAEO_STATE_BLOCKED) |
| 3 | Add concurrency ordering rule | Added INV-CAEO-11: Concurrency Resolution Rule. CAEO resolves from current CL truth after applying concurrent event set, not arrival order. | §9 |
| 4 | Define grace vs extension ordering | Added locked evaluation order at T2: extension check first, grace window second, access block last. | §6 (T2) |
| 5 | Add idempotency / replay invariant | Added INV-CAEO-12: Idempotency and Replay Safety. State recomputable from authoritative inputs, consistent with EC-01 and SS-03. | §9 |
| 6 | Clarify enforcement ownership for captive portal | Levers and consequence mapping now say "CAEO emits access intent; enforcement layer executes on device." Decision vs execution cleanly separated. | §5 (levers), §7 (consequence mapping) |
| 7 | Sharpen extension accumulation boundary | INV-CAEO-09 now specifies "distinct BLOCKED_BY_SUPPLY intervals" with explicit interval definition (T4 entry to T5a/T5b exit). | §9 (INV-CAEO-09) |

---

## Version History

| Version | Date | Change | Author |
|---|---|---|---|
| v1.0 | 2026-03-19 | Initial release. 13 OSTF sections. 3 states (ENABLED, BLOCKED, BLOCKED_BY_SUPPLY), 7 transitions + T1-edge, 4 levers, 12 invariants, 5 trade-offs. Extension mechanism with absolute time threshold. CUSTOMER_RECHARGE_VALIDATOR as named system surface (CRV-SPEC-01 produced concurrently). Grace window parameter (default 0). 5 proposed ESR events, 2 proposed SPR parameters, 1 proposed service (CAES), 1 proposed named system surface. 2 consultant review rounds (15 fixes total). LOCKED by Founder. | Satyam (Founder Lock) |

---

*Customer Access Entitlement OS v1.0 — LOCKED — March 19, 2026 — Wiom Internal*
