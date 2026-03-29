# Why the Wiom Platform Architecture Is Designed This Way

**From:** Satyam
**To:** Engineering Team
**Read this FIRST — before any other document.**

---

## 1. The problem we are solving

Wiom is not a typical SaaS product or CRUD backend.
We are building a **system that coordinates thousands of real-world service interactions**:

* customer requests
* CSP installation and servicing
* prepaid recharge cycles
* quality monitoring
* partner incentives
* enforcement actions
* partner exits
* device custody

All of these processes interact with each other and affect money, service availability, and customer experience.

In systems like this, the biggest risks are:

* **conflicting state ownership**
* **silent data drift between services**
* **untraceable operational decisions**
* **replay failures during recovery**
* **business logic leaking across teams**

The architecture is designed specifically to eliminate those risks.

---

## 2. The core design principle

The entire system is built around one simple rule:

```
State + Event -> New State -> Signal
```

Every change in the system must be represented by an **event**, and every state is owned by exactly **one service**.

This gives us three guarantees:

1. **Single source of truth** for each domain
2. **Complete audit trail** of how the system reached its current state
3. **Deterministic replay** — the system can always rebuild itself from the event log

This is the foundation of the platform.

---

## 3. Why we separated the system into OS domains

Each OS represents a **governed domain of truth**.

Examples:

| OS                      | What it owns                      |
| ----------------------- | --------------------------------- |
| Connection Lifecycle OS | the lifecycle of a connection     |
| Demand & Allocation OS  | which CSP serves which connection |
| Quality OS              | SLA compliance                    |
| Enforcement OS          | partner restrictions              |
| Compensation OS         | partner earnings                  |
| Exit OS                 | partner exit flows                |
| Capacity OS             | zone topology and supply          |
| Asset Custody OS        | device lifecycle                  |

Each domain has **one service and one state store**.

This prevents:

* multiple services writing the same state
* circular dependencies between teams
* business rules spreading across codebases

---

## 4. Why everything runs through events

In distributed systems, direct service calls create hidden dependencies.

Instead, we use an **Event Bus**.

Services communicate only through events.

Benefits:

* loose coupling between services
* easier debugging
* full replay capability
* horizontal scalability
* reliable audit trail

The **Event Schema Registry** ensures that every event has:

* one authoritative emitter
* a defined payload
* replay behavior

No service can invent new events.

---

## 5. Why replay safety matters

In real systems things fail:

* services crash
* databases corrupt
* infrastructure restarts

When that happens, we must be able to **rebuild state safely**.

Our rule is:

* **Fact events** reconstruct system state
* **Command events** are never replayed

This prevents things like:

* paying a partner twice
* sending duplicate notifications
* triggering operational workflows again

---

## 6. Why read models are separate

The system distinguishes between:

```
truth
vs
visibility
```

Truth lives in OS state stores.

Visibility is produced by the **Read Model Service (RMS)**.

RMS builds dashboards and views but **never becomes a source of truth**.

This avoids a common failure mode where dashboards accidentally become operational authority.

---

## 7. Why we enforce strict boundaries

Certain rules exist specifically to prevent long-term platform drift:

* no service reads another service's database
* no service emits events it does not own
* no replay may trigger side effects
* read models cannot infer business state

These rules keep the system stable as it grows.

Without them, large distributed systems eventually become impossible to reason about.

---

## 8. Why we invested this much in architecture

Wiom is effectively a **marketplace + operations platform + financial ledger + device network**.

As scale grows:

* partner behavior changes
* operational complexity increases
* financial flows multiply
* regulatory and audit requirements appear

A weak architecture would eventually force a complete rewrite.

This architecture is designed so the system can scale **without losing control of truth or governance**.

---

## 9. What this means for engineering

Engineering now owns:

* implementation technology choices
* infrastructure design
* deployment topology
* monitoring and observability
* performance tuning

But the **system contracts are fixed**:

* OS state ownership
* event definitions
* replay rules
* visibility rules

Your job is to implement the system **within those contracts**.

---

## 10. The intended outcome

If implemented correctly, this architecture gives us:

* deterministic system behavior
* full operational traceability
* safe recovery from failures
* modular service evolution
* clear engineering ownership boundaries

In short:

**a platform we can trust as the company scales.**
