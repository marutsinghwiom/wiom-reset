# Stage 4 — CEF Conformance

**What it checks:** Does each service use standard CEF patterns where applicable? No local invention of cross-cutting concerns.
**Tool:** Manual check against CEF v1.0 Applicability Matrix (§11).
**When to run:** Before codegen reaches CEF-dependent handlers. Also as fourth stage of master audit.
**Time:** ~15 minutes per spec (check matrix, verify references).
**Blocked until:** CEF v1.0 is locked by Devender.

---

## CEF Location

`context/architecture/cef/CEF_v2_0_DRAFT.md` (supersedes v1.0)
`context/architecture/cef/CEF_v1_0_Template.md` (historical reference)

**Status:** CEF v2.0 DRAFT — pending consultant review + Satyam sign-off. Supersedes v1.0.

---

## The 11 CEF Patterns

| § | Pattern | What it standardizes | Without it |
|---|---|---|---|
| 1 | Event Ordering Buffer | Per-partition-key sequencing, out-of-order handling | 15 services invent 15 ordering solutions |
| 2 | Precedence Resolution | Same-timestamp conflict resolution, SUPERSEDED logging | Precedence rules exist but no runtime mechanism |
| 3 | Replay Isolation | Emission suppression during replay, COMMAND skip | Replay replays side effects |
| 4 | Duplicate Handling | processed_events with PROCESSED/DUPLICATE/SUPERSEDED/FAILED status | Only basic dedup, no status tracking |
| 5 | Ingress Pattern | Separate IngressController from EventController | Bus events and app events use same auth model |
| 6 | Audit Record Completeness | csp_id at time of transition in audit logs | Missing relationship context |
| 7 | Event Class Enum | INTERNAL added to event_class | Schema validation rejects INTERNAL events |
| 8 | Field Naming (snake_case) | All payload fields snake_case | camelCase on wire |
| 9 | Correlation vs Trace ID | correlationId ≠ traceId | Observability traces broken |
| 10 | System-Wide Event Log | Per-service archives → Snowflake | Operational dependency on analytics store |
| 11 | Applicability Matrix | Which patterns apply to which services | Teams debate applicability |

---

## Applicability Matrix (from CEF §11)

| Service | §1 Ordering | §2 Precedence | §3 Replay | §4 Dup Status | §5 Ingress | §6 Audit | §7 Enum | §8 Naming | §9 Correlation |
|---|---|---|---|---|---|---|---|---|---|
| CLS | YES | YES | YES | YES | YES | YES | YES | YES | YES |
| DAS | YES/TBD | YES | YES | YES | NO | YES | YES | YES | YES |
| QS | TBD | TBD | YES | YES | YES | YES | YES | YES | YES |
| ES | TBD | TBD | YES | YES | NO | YES | YES | YES | YES |
| CS | TBD | TBD | YES | YES | NO | YES | YES | YES | YES |
| PS | YES | YES | YES | YES | NO | YES | YES | YES | YES |
| ACS | TBD | TBD | YES | YES | NO | YES | YES | YES | YES |
| XS | TBD | TBD | YES | YES | NO | YES | YES | YES | YES |
| CIS | TBD | TBD | YES | YES | NO | YES | YES | YES | YES |
| SRS | YES | YES | YES | YES | YES | YES | YES | YES | YES |
| CCS | TBD | TBD | YES | YES | NO | YES | YES | YES | YES |
| CAES | TBD | TBD | YES | YES | NO | YES | YES | YES | YES |
| ONB | TBD | TBD | YES | YES | NO | YES | YES | YES | YES |
| RV | NO | NO | NO | NO | NO | NO | YES | YES | NO |
| CRV | NO | NO | NO | NO | NO | NO | YES | YES | NO |

**TBD = Devender resolves during CLS/DAS build. Must become YES/NO before CEF locks.**

---

## How to Check CEF Conformance Per Spec

For each applicable CEF section, verify the build spec:

1. **References CEF:** Build spec §2 (or equivalent) declares "This service implements CEF v1.0 for: [applicable sections]"
2. **Does not invent locally:** No ordering buffer, precedence resolver, ingress controller, or replay filter invented in the spec — all reference CEF
3. **processed_events schema matches CEF §4:** Has processing_status column (PROCESSED/DUPLICATE/SUPERSEDED/FAILED), PK = (event_id, partition_key)
4. **Payload fields are snake_case (CEF §8):** No camelCase in ESR payload definitions
5. **correlationId not mapped to traceId (CEF §9):** No "Micrometer traceId via MDC" in correlationId description
6. **Emitted events classified standalone/workflow-chain (CEF §9):** Each event declares whether it includes correlationId

---

## Known Universal Gaps (March 24 Audit)

These affect ALL 13 stateful services:

| Gap | Current state | CEF fix |
|---|---|---|
| processed_events missing processing_status | Basic event_id dedup only | CEF §4 adds PROCESSED/DUPLICATE/SUPERSEDED/FAILED |
| No EventOrderingBuffer | State-guard rejection as proxy | CEF §1 provides sequencing buffer |
| No SUPERSEDED logging | Precedence losers silently discarded | CEF §2 logs with superseded_by |
| No ReplayModeFilter | Idempotency as implicit replay | CEF §3 provides explicit replay isolation |
| camelCase payload fields | All specs use camelCase | CEF §8 mandates snake_case |
| correlationId = traceId | All specs conflate them | CEF §9 separates domain vs observability |
| No event classification | Zero specs classify standalone vs chain | CEF §9 mandates per-event classification |
| No IngressController | All use ServiceAuthorizationFilter for both | CEF §5 separates bus vs app ingress |

**None of these can be fixed until CEF v1.0 locks.** They are systemic, not per-spec.

---

*Stage 4 of 5 | Master Audit Execution Order*
