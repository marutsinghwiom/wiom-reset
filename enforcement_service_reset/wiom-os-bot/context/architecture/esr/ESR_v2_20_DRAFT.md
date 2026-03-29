# Wiom Event Schema Registry v2.20

**Status:** DRAFT — pending Adit cross-review + Satyam sign-off
**Date:** March 27, 2026
**Supersedes:** v2.19 (March 23, 2026)
**Depends On:** Runtime Architecture v2.14 (DRAFT), all locked OSes, BDN v2.4 FINAL, CAEO v1.0, CRV-SPEC-01
**Extends:** Runtime Architecture v2.14 Section 5 Event Authority Registry
**Governs:** Payload contracts for all 119 canonical events + 3 internal events (122 total) in the Wiom OS universe
**v2.20 Migration:** Added Glue Schema ID per event (119 registered, 3 INTERNAL exempt). Added Glue integration note to base envelope. No event names, payload fields, emitter/consumer lists, entity scopes, or partition keys changed.

---

## Purpose

The Event Authority Registry (Runtime Architecture Section 5) defines every event's authoritative emitter, class, and replay behavior. That is authority and classification.

This registry adds the payload contract: exact field names, types, required/optional status, entity keys, partition keys, consumers, validation rules, and versioning constraints. Together they form the complete engineering contract for every event in the system.

**This registry translates locked architecture. It introduces no new events, no new fields beyond what locked OS contracts require, and no new authority.**

---

## Governing Constraints

**ESR-01 -- Field traceability:** Every field in every event schema must trace to either (a) a locked OS contract, appendix, or runtime rule, or (b) the universal base event envelope (Section 1). Fields without a traceable source are rejected. The test: *"Show me the locked document that requires this field."* If unanswerable, the field is excluded.

**ESR-02 -- No new events:** This registry may only document events already present in Runtime Architecture Section 5 Event Authority Registry. New events require a Runtime Architecture amendment first.

**ESR-03 -- Envelope integrity:** Every event must conform to the base envelope exactly. Event-specific payload fields may extend the envelope but may not override or redefine any envelope field.

**ESR-04 -- No engineering additions:** Engineering may not add fields to canonical event payloads without a registry amendment. Debug fields, retry context, internal scores, and derived metadata are prohibited in canonical events. Service-internal metadata must remain in service-local logs or non-canonical envelopes that never cross service boundaries. See ESR-12.

**ESR-05 -- Suppression boundary:** Fields classified as SUPPRESSED for specific roles per Visibility OS v1.1 Section 4.3 must not be re-exposed through read model projections. Suppression is enforced at the projection layer (VM-07), not here. This registry defines the canonical payload; Visibility OS governs what is exposed from it.

**ESR-06 -- Entity scope binding:** entity_scope determines both entity_id type and partition_key. These are not independent choices -- engineers must use the Section 1.1 entity scope mapping table. Deviating from the table is a registry defect.

**ESR-07 -- System scope rule:** entity_scope = system requires entity_id to be absent. Presence of entity_id in a system-scoped event is a validation failure.

**ESR-08 -- Correlation ID usage:** correlation_id must only be present when the event is part of a multi-event workflow chain. Standalone events must omit correlation_id. Validation failure: correlation_id present on a standalone event.

**ESR-09 -- Consumer definition:** In this registry, "consumer" refers to the runtime service that processes the event from the Event Bus -- not the OS name. Consumers are service implementations defined in Runtime Architecture Section 1 Service Ownership Model. Engineers must map OS names to services using that registry.

**ESR-10 -- Authority cross-check:** For every event in this registry: (a) event_type must appear in Runtime Architecture Section 5 Event Authority Registry, (b) source_service must match the authoritative emitter defined there, (c) event_class must match the class defined there. Any mismatch is a registry defect -- ESR cannot drift from its upstream authority.

**ESR-11 -- Projection event rule:** Events classified as PROJECTION represent advisory system observations. Projection events must never mutate OS state, trigger OS state transitions, or serve as the sole input to governance decisions. Consumers may combine projections with authoritative Fact events but must not treat projections as truth. Aligns with Runtime Architecture EC-03.

**ESR-12 -- Canonical field naming:** Event payloads may only contain fields defined in this registry. Debug fields, retry context, internal scoring, and instrumentation metadata must not appear in canonical event payloads. Such metadata belongs in service-local logs or non-canonical envelopes.

**ESR-13 -- Base envelope immutability:** Fields defined in the Universal Base Event Envelope (Section 1) are immutable. They may not be renamed, removed, or re-typed without a Runtime Architecture amendment. A registry amendment alone is insufficient.

---

## Trigger Ownership Rule v1.0 (Cross-Reference)

The following rule is locked as a cross-system architecture principle. It governs all services, not CLS alone. Recorded here for ESR reference.

> Any event that deterministically causes a canonical state transition in a service's state machine must be recorded in the Event Log as a canonical Fact under the RA event taxonomy, and must be bus-visible. Such events must not be classified as Commands or Projections. The service whose state machine depends on the transition owns the trigger definition and the emission of the canonical Fact. Shared timer infrastructure may schedule or execute the trigger, but does not become the semantic owner of the event and is not a valid entry in the Event Authority Registry under EA-01. Technology choice for scheduling is engineering-owned. Semantic ownership of the resulting Fact is not.

**Implication for ESR:** Any timeout or completion event that deterministically causes a state transition must appear in the Event Authority Registry with its owning domain service as the authoritative emitter. Timer infrastructure components are not valid emitter entries.

---

## Section 1: Universal Base Event Envelope

Every event in the system carries these fields. They are fixed. No event may override or redefine them.

| Field | Type | Required | Source | Notes |
|---|---|---|---|---|
| `event_id` | UUID | Yes | Runtime Architecture Section 6 IC-02 | Global idempotency key. Globally unique per emitting service. |
| `event_type` | String (enum) | Yes | Runtime Architecture Section 5 EA-01 | Canonical event name -- must match Event Authority Registry exactly. |
| `event_version` | Integer | Yes | Runtime Architecture EV-01 | Schema version. Starts at 1. Increments backward-compatibly only. |
| `event_class` | Enum: FACT / COMMAND / PROJECTION / INTERNAL | Yes | Runtime Architecture Section 3.4 | Determines replay behavior. Fixed at emission. Uppercase required -- must match Runtime Architecture Section 3.4 exactly for schema validation. |
| `event_timestamp` | ISO-8601 UTC | Yes | Runtime Architecture Section 7 ORD-01b | Time of emission by source service. Not processing time. |
| `source_service` | String | Yes | Runtime Architecture Section 5 EA-01 | Authoritative emitter. Must match Event Authority Registry. |
| `entity_scope` | Enum: connection / csp / zone / asset / system | Yes | Runtime Architecture Section 7 ORD-02a | Entity type this event is about. |
| `entity_id` | UUID (connection/csp/asset) or String (zone) | Conditional | Runtime Architecture Section 7 ORD-02a | Required when entity_scope = connection, csp, zone, or asset. Absent when entity_scope = system. Type: UUID when entity_scope = connection, csp, or asset; String when entity_scope = zone. Value = connection_id / csp_id / zone_id / netbox_id respectively. |
| `partition_key` | String | Yes | Runtime Architecture Section 7 ORD-02a | Bus ordering key. Equals entity_id for non-system events. Equals event_id for system-scoped events. |
| `correlation_id` | UUID | Optional | Runtime Architecture Section 10 FR-02 / ESR-08 | Present only when event is part of a multi-event workflow chain. All events in the same workflow share one correlation_id. Standalone events must omit it. Validation failure: present on a standalone event. |

**Base envelope rule:** Fields listed above are present in every event. The payload sections below document only event-specific fields added beyond the base envelope.

**Glue Schema Registry integration (v2.20):** The `event_version` field serves as the schema version for Glue Schema Registry validation. The `HttpRoutingPublisher` passes `event_version` as the `X-Schema-Version` HTTP header during dispatch. Glue validates the outbound event payload against the registered JSON schema for `(event_type, event_version)`. INTERNAL events (event_class = INTERNAL) are NOT registered in Glue — they do not cross service boundaries. Only FACT, COMMAND, and PROJECTION events require Glue registration. Per-event Glue Schema IDs are listed in each event's metadata block below.

### Section 1.1: Entity Scope Mapping

Single authoritative reference. entity_scope, entity_id type, and partition_key are bound together -- not independent choices. Engineers must not derive their own mapping.

| entity_scope | entity_id type | entity_id value | partition_key |
|---|---|---|---|
| connection | UUID | connection_id | connection_id |
| csp | UUID | csp_id | csp_id |
| zone | String | zone_id | zone_id |
| asset | UUID | netbox_id | netbox_id |
| system | absent | -- | event_id |

**ESR-06:** entity_scope determines both entity_id type and partition_key. These are not independent choices -- use this table.

**ESR-07:** entity_scope = system requires entity_id to be absent from the event payload. Presence of entity_id in a system-scoped event is a validation failure. System-scoped events use event_id as partition_key because no shared entity ordering constraint exists across system-scoped events -- each is independently ordered.

**BE-02:** If entity_scope = system, entity_id must be absent. Presence of entity_id in a system-scoped event is a validation failure and must be rejected at the Event Bus ingestion layer before processing.

**BE-03:** If entity_scope = asset, entity_id = netbox_id (UUID). Partition key = netbox_id. Per Runtime Architecture v2.1 ORD-02a: ACS is the sole authoritative emitter of asset-scoped events.

### Section 1.2: Idempotency Keys

Single reference for idempotency key composition. Consumers must use these keys -- not event_id alone -- to detect duplicates.

| Event scope | Idempotency key | Rationale |
|---|---|---|
| CLS-consumed events (events entering CLS) | event_id + connection_id | CL OS v1.1 Section 7.1 -- per-event-type idempotency keys |
| OS-to-OS events (between other services) | event_id | Globally unique per emitting service (IC-02) |
| System-scoped events | event_id | No entity_id present; event_id is the natural key |

---

## Section 2: Naming Normalisation

Several events in Runtime Architecture Section 5 use dynamic suffixes: `ZONE_REDUNDANCY_PRESSURE_{ZONE_ID}`, `CSP_ZONE_ELIGIBILITY_{CSP_ID}_{ZONE_ID}`. This registry normalises all event names to static canonical strings. The dynamic identifiers move into payload fields.

| Runtime Architecture Name | Registry Canonical Name | Normalisation |
|---|---|---|
| `ZONE_REDUNDANCY_PRESSURE_{ZONE_ID}` | `ZONE_REDUNDANCY_PRESSURE` | zone_id in payload |
| `ZONE_REDUNDANCY_CRITICAL_{ZONE_ID}` | `ZONE_REDUNDANCY_CRITICAL` | zone_id in payload |
| `CSP_ZONE_ELIGIBILITY_{CSP_ID}_{ZONE_ID}` | `CSP_ZONE_ELIGIBILITY` | csp_id + zone_id in payload |
| `ZONE_DEFINITION_{ZONE_ID}` | `ZONE_DEFINITION` | zone_id in payload |
| `ZONE_CLASSIFICATION_{ZONE_ID}` | `ZONE_CLASSIFICATION` | zone_id in payload |
| `ZONE_SUPPLY_PRESSURE_{ZONE_ID}` | `ZONE_SUPPLY_PRESSURE` | zone_id in payload |
| `DECLINE_PATTERN_{CSP_ID}` | `DECLINE_PATTERN` | csp_id in payload |

---

## Section 3: Event Schemas

**Consumer note:** Consumers listed per event are runtime services, not OS names. See ESR-09. Engineers must map OS names to services using Runtime Architecture Section 1 Service Ownership Model.

Events are organised by source OS. Within each OS, Facts precede Commands, which precede Projections.

---

### 3.1 Connection Lifecycle OS (CLS)

**Service:** Connection Lifecycle Service (CLS)
**OS:** Connection Lifecycle OS v1.3 (LOCKED)
**Entity scope for all CLS events:** connection (except where noted)
**Events:** 9 (7 Facts + 2 Internal)

---

#### EVENT: CL_CONNECTION_REQUESTED

1. **Event name:** `CL_CONNECTION_REQUESTED`
2. **Authoritative emitter:** Connection Lifecycle Service (CLS)
3. **Event class:** FACT
4. **Source OS:** Connection Lifecycle OS v1.2
5. **Consumers:** DAS (required), QS (required), projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.CL_CONNECTION_REQUESTED.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `connection_id` | UUID | Yes | Newly created connection object identifier | CL OS v1.1 Section 4, Section 7.3 |
| `customer_id` | UUID | Yes | Customer requesting the connection | CL OS v1.1 Section 2.2 |
| `zone_id` | String | Yes | Zone in which connection is requested | CL OS v1.1 Section 7.3 |
| `entry_reason` | Enum: NEW / RETRY | Yes | NEW = first request; RETRY = re-entry after install failure | CL OS v1.1 Section 7.4 |
| `retry_count` | Integer | Conditional | Required when entry_reason = RETRY. Count of prior PENDING_INSTALL to REQUESTED cycles for this connection. | CL OS v1.1 Section 7.4, P78 |
| `requested_at` | ISO-8601 UTC | Yes | Timestamp of original customer request | CL OS v1.1 Section 7.3 |
| `parallel_install_warning` | Boolean | Conditional | Set to `true` by CLS if customer_id already has an existing connection in REQUESTED or PENDING_INSTALL state at time of this request. Scope: customer-wide -- any zone. Set to `false` or absent if no parallel in-flight installation exists. D&A OS must not assign a second CSP while this flag is `true`. | OI-CLS-06 founder decision |
| `existing_csp_id` | UUID | Conditional | UUID of the CSP currently serving this customer_id in this zone_id (ACTIVE connection). Scope: zone-scoped. Null if no active connection exists for this customer in this zone. D&A OS reads this as a routing preference hint. | OI-CLS-06 founder decision |

10. **Required fields:** connection_id, customer_id, zone_id, entry_reason, requested_at
11. **Conditional fields:** retry_count (required only when entry_reason = RETRY); parallel_install_warning (when parallel in-flight exists); existing_csp_id (when active connection exists in same zone)
12. **Validation failures:** Missing connection_id -> reject. entry_reason = RETRY with absent retry_count -> reject. retry_count present with entry_reason = NEW -> reject. parallel_install_warning absent -> treat as false (backward-compatible default). existing_csp_id absent -> treat as null (no routing preference -- backward-compatible).
13. **Replay notes:** FACT. Reconstruct connection object in REQUESTED state from this event. Replay must not re-emit routing triggers. DAS reconstructs routing state from its own events. parallel_install_warning and existing_csp_id are informational fields -- replay must not re-trigger D&A routing logic based on them.
14. **Version notes:** event_version = 1. Adding optional fields is backward-compatible. entry_reason enum extension requires EV-02 process.
15. **Source references:** CL OS v1.1 Section 7.3, Section 7.4, Section 2.2, OI-CLS-06 founder decision

**D&A OS consumption rules:**

| Field | D&A consumption rule |
|---|---|
| `parallel_install_warning = true` | Block CSP assignment for this connection_id until parallel_install_warning resolves. Resolution = prior in-flight connection reaches ACTIVE, DEACTIVATED, or REQUESTED (retry). Emit no ALLOCATION_ACCEPTED until resolved. |
| `existing_csp_id` present and non-null | Apply same-CSP routing preference -- offer assignment to existing_csp_id first. If that CSP declines, is at capacity, or is ineligible, proceed with normal routing. Not a hard constraint. |
| Both absent / false / null | Normal routing -- no constraint, no preference |

---

#### EVENT: CL_STATE_CHANGED

1. **Event name:** `CL_STATE_CHANGED`
2. **Authoritative emitter:** CLS
3. **Event class:** INTERNAL
4. **Source OS:** Connection Lifecycle OS v1.2
5. **Consumers:** CLS (self-consumed for audit trail and state ordering). No external consumers — all downstream services consume specific typed events (CL_CONNECTION_ACTIVATED, CL_CONNECTION_DEACTIVATED, CL_DEACTIVATION_INITIATED, etc.) instead. Reclassified from FACT to INTERNAL per Step 1.5 consultant review (CLS-B1).
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** N/A — INTERNAL event, not registered in Glue Schema Registry per CEF v2.0 §7

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `connection_id` | UUID | Yes | Connection transitioning | CL OS v1.1 Section 7.2 |
| `previous_state` | Enum (CL OS states) | Yes | State before transition | CL OS v1.1 Section 7.2 |
| `new_state` | Enum (CL OS states) | Yes | State after transition | CL OS v1.1 Section 7.2 |
| `csp_id` | UUID | Yes | Currently assigned CSP at time of transition | CL OS v1.1 Section 7.2 |
| `zone_id` | String | Yes | Connection's zone | CL OS v1.1 Section 7.2 |
| `transition_reason` | Enum | Yes | Machine-readable reason: RECHARGE_EXPIRED / RECHARGE_CONFIRMED / USER_DEACTIVATION_REQUEST / SYSTEM_DEACTIVATION / PAUSE_DURATION_EXCEEDED / ALLOCATION_ACCEPTED / INSTALLATION_COMPLETE / INSTALLATION_FAILED / REQUEST_EXPIRED / USER_CANCELLATION / DEACTIVATION_COMPLETE / REASSIGNMENT_ATTRIBUTE_UPDATE | CL OS v1.1 Section 7.3 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** previous_state = new_state -> reject (no-op transitions are not emitted). Invalid state enum -> reject.
13. **Replay notes:** INTERNAL. Audit-trail only. Not used for state machine reconstruction by external consumers. External consumers reconstruct state from specific typed events (CL_CONNECTION_ACTIVATED, CL_CONNECTION_DEACTIVATED, etc.).
14. **Version notes:** event_version = 1. transition_reason enum extension is backward-compatible if consumers tolerate unknown values (EV-03).
15. **Source references:** CL OS v1.1 Section 7.2, Section 7.4

---

#### EVENT: CL_CONNECTION_ACTIVATED

1. **Event name:** `CL_CONNECTION_ACTIVATED`
2. **Authoritative emitter:** CLS
3. **Event class:** FACT
4. **Source OS:** Connection Lifecycle OS v1.2
5. **Consumers:** CS, QS, CCS, CAES (req — CAEO instantiation T1 + supply restoration T5), projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.CL_CONNECTION_ACTIVATED.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `connection_id` | UUID | Yes | Activated connection | CL OS v1.1 Section 7.4 |
| `customer_id` | UUID | Yes | Connection's customer | CL OS v1.1 Section 2.2 |
| `csp_id` | UUID | Yes | Assigned CSP at activation | CL OS v1.1 Section 7.4 |
| `zone_id` | String | Yes | Connection's zone | CL OS v1.1 Section 7.2 |
| `activation_source` | Enum: INITIAL / RESUME | Yes | Whether activation is from install (INITIAL) or recharge resume (RESUME). Canonical enum per CLS-B4 — domain language, extensible. | CL OS v1.1 Section 4 (T2, T5 transitions) |
| `activated_at` | ISO-8601 UTC | Yes | Timestamp of ACTIVE state entry | CL OS v1.1 Section 7.2 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** activation_source not in enum -> reject. activated_at absent -> reject.
13. **Replay notes:** FACT. Reconstruct ACTIVE state. Compensation OS and Quality OS both depend on this event to begin their measurement windows. DAS derives active_count from this event (Runtime Architecture RM-02a).
14. **Version notes:** event_version = 1.
15. **Source references:** CL OS v1.1 Section 7.4, Section 4 T2/T6 transitions, Runtime Architecture RM-02a

---

#### EVENT: CL_CONNECTION_PAUSED

1. **Event name:** `CL_CONNECTION_PAUSED`
2. **Authoritative emitter:** CLS
3. **Event class:** FACT
4. **Source OS:** Connection Lifecycle OS v1.2
5. **Consumers:** CCS, QS, CAES (req — BLOCKED_BY_SUPPLY transition T4), projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.CL_CONNECTION_PAUSED.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `connection_id` | UUID | Yes | Paused connection | CL OS v1.1 Section 7.4 |
| `csp_id` | UUID | Yes | Assigned CSP | CL OS v1.1 Section 7.2 |
| `zone_id` | String | Yes | Connection's zone | CL OS v1.1 Section 7.2 |
| `pause_trigger` | Enum: RECHARGE_EXPIRED | Yes | In v1.1, only RECHARGE_EXPIRED is implemented. Field typed as enum for forward extension. | CL OS v1.1 Section 1 (PAUSED note), Binding Note |
| `paused_at` | ISO-8601 UTC | Yes | Timestamp of PAUSED state entry | CL OS v1.1 Section 7.2 |
| `pause_episode_count` | Integer | Yes | Count of PAUSED episodes for this connection including this one. Signals P80 threshold to Visibility OS. | CL OS v1.1 P80 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** pause_trigger not in enum -> reject. pause_episode_count < 1 -> reject.
13. **Replay notes:** FACT. Reconstruct PAUSED state. DAS subtracts from active_count on this event (Runtime Architecture RM-02a). P76 timer starts at paused_at.
14. **Version notes:** event_version = 1.
15. **Source references:** CL OS v1.1 Section 1, Section 7.4, Binding Note, P76, P80

---

#### EVENT: CL_DEACTIVATION_INITIATED

1. **Event name:** `CL_DEACTIVATION_INITIATED`
2. **Authoritative emitter:** CLS
3. **Event class:** FACT
4. **Source OS:** Connection Lifecycle OS v1.2
5. **Consumers:** CS, ACS, DAS, CCS, projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.CL_DEACTIVATION_INITIATED.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `connection_id` | UUID | Yes | Connection entering PENDING_DEACTIVATION | CL OS v1.1 Section 7.4 |
| `csp_id` | UUID | Yes | Assigned CSP | CL OS v1.1 Section 7.2 |
| `zone_id` | String | Yes | Connection's zone | CL OS v1.1 Section 7.2 |
| `deactivation_reason` | Enum: USER_DEACTIVATION_REQUEST / SYSTEM_DEACTIVATION / PAUSE_DURATION_EXCEEDED | Yes | Reason for deactivation initiation | CL OS v1.1 Section 7.3, P76 |
| `initiated_at` | ISO-8601 UTC | Yes | Timestamp of PENDING_DEACTIVATION entry | CL OS v1.1 Section 7.2 |
| `previous_state` | Enum: ACTIVE / PAUSED | Yes | Connection state before deactivation initiated. Extendable — consumers must reject/log unknown values. | CCS-F02 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** deactivation_reason not in enum -> reject. Missing csp_id -> reject. previous_state not in {ACTIVE, PAUSED} -> reject/log.
13. **Replay notes:** FACT. This is the downstream Fact produced when CLS processes SYSTEM_DEACTIVATION (Command). Per Runtime Architecture EC-02a: replay reconstructs deactivated state from this Fact and CL_CONNECTION_DEACTIVATED -- not by re-executing SYSTEM_DEACTIVATION.
14. **Version notes:** event_version = 1.
15. **Source references:** CL OS v1.1 Section 7.4, Section 7.3, Runtime Architecture EC-02a, EC-05, CCS-F02

---

#### EVENT: CL_CONNECTION_DEACTIVATED

1. **Event name:** `CL_CONNECTION_DEACTIVATED`
2. **Authoritative emitter:** CLS
3. **Event class:** FACT
4. **Source OS:** Connection Lifecycle OS v1.2
5. **Consumers:** DAS (req), CS (req), QS (req — mid-window deactivation logic, migrated from CL_STATE_CHANGED per CLS-B1), projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.CL_CONNECTION_DEACTIVATED.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `connection_id` | UUID | Yes | Deactivated connection | CL OS v1.1 Section 4 (DEACTIVATED state) |
| `csp_id` | UUID | Yes | Final assigned CSP | CL OS v1.1 Section 7.2 |
| `zone_id` | String | Yes | Connection's zone | CL OS v1.1 Section 7.2 |
| `deactivation_reason` | Enum: USER_DEACTIVATION_REQUEST / SYSTEM_DEACTIVATION / PAUSE_DURATION_EXCEEDED | Yes | Propagated from CL_DEACTIVATION_INITIATED | CL OS v1.1 Section 7.3 |
| `deactivated_at` | ISO-8601 UTC | Yes | Timestamp of DEACTIVATED state entry | CL OS v1.1 Section 4 |
| `via_timeout` | Boolean | Yes | True if deactivation completed via P77 timeout rather than downstream confirmation | CL OS v1.1 P77 note |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** Missing deactivated_at -> reject. Missing via_timeout -> reject (must be explicit -- no default assumption).
13. **Replay notes:** FACT. DEACTIVATED is terminal. Connection object becomes immutable. via_timeout = true signals downstream OSes that their obligations persist independently.
14. **Version notes:** event_version = 1.
15. **Source references:** CL OS v1.1 Section 4, P77

---

#### EVENT: CL_CSP_CHANGED

1. **Event name:** `CL_CSP_CHANGED`
2. **Authoritative emitter:** CLS
3. **Event class:** FACT
4. **Source OS:** Connection Lifecycle OS v1.2
5. **Consumers:** CS (required), QS (required), projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.CL_CSP_CHANGED.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `connection_id` | UUID | Yes | Connection whose CSP attribution changed | CL OS v1.1 Section 7.4, Section 7.5 |
| `previous_csp_id` | UUID | Yes | CSP prior to reassignment | CL OS v1.1 Section 7.4 |
| `new_csp_id` | UUID | Yes | CSP after reassignment | CL OS v1.1 Section 7.4 |
| `zone_id` | String | Yes | Connection's zone | CL OS v1.1 Section 7.2 |
| `changed_at` | ISO-8601 UTC | Yes | Timestamp of csp_id attribute update | CL OS v1.1 Section 7.4 |
| `reassignment_reason` | Enum: EXIT_TRIGGERED / ENFORCEMENT_TRIGGERED / CAPACITY_TRIGGERED / QUALITY_TRIGGERED | Yes | Reason sourced from REASSIGNMENT_COMPLETE payload | D&A OS v1.2 Appendix A Section A.2 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** previous_csp_id = new_csp_id -> reject (no-op). Missing reassignment_reason -> reject.
13. **Replay notes:** FACT. This is the stock authority event for CSP reassignment. DAS must not emit ALLOC_STOCK_CHANGE for the same reassignment (Runtime Architecture CWB-03).
14. **Version notes:** event_version = 1.
15. **Source references:** CL OS v1.1 Section 7.4/Section 7.5, D&A OS v1.2 Appendix A Section A.2, Runtime Architecture CWB-03

---

#### EVENT: PAUSE_DURATION_EXCEEDED

1. **Event name:** `PAUSE_DURATION_EXCEEDED`
2. **Authoritative emitter:** CLS (internal timeout engine)
3. **Event class:** INTERNAL
4. **Source OS:** Connection Lifecycle OS v1.2
5. **Consumers:** CLS (self-consumed -- triggers T8 transition to PENDING_DEACTIVATION). No external consumers.
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** N/A — INTERNAL event, not registered in Glue Schema Registry per CEF v2.0 §7

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `connection_id` | UUID | Yes | Connection that exceeded P76 | CL OS v1.1 P76, Section 4 |
| `csp_id` | UUID | Yes | Assigned CSP | CL OS v1.1 Section 7.2 |
| `paused_at` | ISO-8601 UTC | Yes | Timestamp when PAUSED state was entered (P76 timer start) | CL OS v1.1 P76 |
| `exceeded_at` | ISO-8601 UTC | Yes | Timestamp when P76 threshold was crossed | CL OS v1.1 P76 |
| `pause_duration_days` | Integer | Yes | Actual duration in days from paused_at to exceeded_at | CL OS v1.1 P76 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** exceeded_at < paused_at -> reject. pause_duration_days < P76 value -> reject.
13. **Replay notes:** INTERNAL. Self-consumed timer event that triggers T8 deactivation path. Audit-trail only. Do not re-trigger timer during replay.
14. **Version notes:** event_version = 1.
15. **Source references:** CL OS v1.1 P76, Section 4 (T8 transition)

---

#### EVENT: REQUEST_EXPIRED

1. **Event name:** `REQUEST_EXPIRED`
2. **Authoritative emitter:** CLS (internal timeout engine)
3. **Event class:** FACT
4. **Source OS:** Connection Lifecycle OS v1.2
5. **Consumers:** CLS (self -- triggers REQUESTED to DEACTIVATED), DAS, projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.REQUEST_EXPIRED.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `connection_id` | UUID | Yes | Connection whose request expired | CL OS v1.1 P75, Section 7.3 |
| `customer_id` | UUID | Yes | Customer whose request expired | CL OS v1.1 Section 2.2 |
| `zone_id` | String | Yes | Zone of the expired request | CL OS v1.1 Section 7.3 |
| `requested_at` | ISO-8601 UTC | Yes | Original request timestamp (P75 timer start) | CL OS v1.1 P75 |
| `expired_at` | ISO-8601 UTC | Yes | Timestamp when P75 was exceeded | CL OS v1.1 P75 |
| `failure_subreason_code` | String | No | e.g., CSP_NO_SHOW, COVERAGE_NOT_FEASIBLE per BDN-CL-02 | BDN-CL-02 |
| `failure_subreason_source` | String | No | CUSTOMER / CSP / SYSTEM | BDN-CL-02 |
| `failure_subreason_confidence` | String | No | HIGH / MEDIUM / LOW | BDN-CL-02 |

10. **Required fields:** connection_id, customer_id, zone_id, requested_at, expired_at
11. **Optional fields:** failureSubreasonCode, failureSubreasonSource, failureSubreasonConfidence
12. **Validation failures:** expired_at < requested_at -> reject.
13. **Replay notes:** FACT. Terminal -- connection goes to DEACTIVATED without PENDING_DEACTIVATION intermediate. Reconstruct from this event.
14. **Version notes:** event_version = 1.
15. **Source references:** CL OS v1.1 P75, Section 7.3

---

### 3.2 Demand & Allocation OS (DAS)

**Service:** Demand & Allocation Service (DAS)
**OS:** Demand & Allocation OS v1.4 (LOCKED)
**Events:** 5 (5 Facts)

---

#### EVENT: ALLOCATION_ACCEPTED

1. **Event name:** `ALLOCATION_ACCEPTED`
2. **Authoritative emitter:** DAS
3. **Event class:** FACT
4. **Source OS:** Demand & Allocation OS v1.4
5. **Consumers:** CLS (triggers REQUESTED to PENDING_INSTALL)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.ALLOCATION_ACCEPTED.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `connection_id` | UUID | Yes | Target connection | D&A OS v1.2 Appendix A Section A.1 |
| `csp_id` | UUID | Yes | Accepting CSP | D&A OS v1.2 Appendix A Section A.1 |
| `allocation_id` | UUID | Yes | D&A OS allocation record for this assignment | D&A OS v1.2 Appendix A Section A.1 |
| `zone_id` | String | Yes | Zone in which allocation was made | D&A OS v1.2 Appendix A Section A.1 |
| `acceptance_timestamp` | ISO-8601 UTC | Yes | When CSP accepted -- must be <= event_timestamp | D&A OS v1.2 Appendix A Section A.1 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** acceptance_timestamp > event_timestamp -> reject. Missing allocation_id -> reject.
13. **Replay notes:** FACT. Reconstruct allocation state. Idempotency key: event_id + connection_id.
14. **Version notes:** event_version = 1.
15. **Source references:** D&A OS v1.2 Appendix A Section A.1

---

#### EVENT: REASSIGNMENT_COMPLETE

1. **Event name:** `REASSIGNMENT_COMPLETE`
2. **Authoritative emitter:** DAS
3. **Event class:** FACT
4. **Source OS:** Demand & Allocation OS v1.4
5. **Consumers:** CLS (attribute update -- triggers CL_CSP_CHANGED)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.REASSIGNMENT_COMPLETE.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `connection_id` | UUID | Yes | Target connection | D&A OS v1.2 Appendix A Section A.2 |
| `csp_id` | UUID | Yes | New (receiving) CSP | D&A OS v1.2 Appendix A Section A.2 |
| `previous_csp_id` | UUID | Yes | Prior CSP being exited | D&A OS v1.2 Appendix A Section A.2 |
| `allocation_id` | UUID | Yes | D&A OS allocation record | D&A OS v1.2 Appendix A Section A.2 |
| `zone_id` | String | Yes | Zone of reassignment | D&A OS v1.2 Appendix A Section A.2 |
| `reassignment_reason` | Enum: EXIT_TRIGGERED / ENFORCEMENT_TRIGGERED / CAPACITY_TRIGGERED / QUALITY_TRIGGERED | Yes | Machine-readable reason for reassignment | D&A OS v1.2 Appendix A Section A.2 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** csp_id = previous_csp_id -> reject. Missing reassignment_reason -> reject.
13. **Replay notes:** FACT. DAS must not emit ALLOC_STOCK_CHANGE for the same reassignment -- CLS emits CL_CSP_CHANGED as the stock truth event.
14. **Version notes:** event_version = 1.
15. **Source references:** D&A OS v1.2 Appendix A Section A.2, Section 7.3

---

#### EVENT: ALLOC_STATE_ROUTING_FAILURE

1. **Event name:** `ALLOC_STATE_ROUTING_FAILURE`
2. **Authoritative emitter:** DAS
3. **Event class:** FACT
4. **Source OS:** Demand & Allocation OS v1.4
5. **Consumers:** XS (required), CCS (required), projection layer (non-required)
6. **Entity scope:** zone
7. **Partition key:** zone_id

**Glue Schema ID:** `wiom.ALLOC_STATE_ROUTING_FAILURE.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `zone_id` | String | Yes | Zone in which routing failed | D&A OS v1.2 |
| `connection_id` | UUID | Yes | Connection for which routing failed | D&A OS v1.2 |
| `failure_reason` | Enum: NO_ELIGIBLE_CSP / ALL_CAPS_FULL / ZONE_INELIGIBLE | Yes | Structural reason for routing failure | D&A OS v1.2, Capacity OS v1.1 |
| `allocation_cycle` | String | Yes | Allocation cycle identifier in which failure occurred | D&A OS v1.2 |
| `failed_at` | ISO-8601 UTC | Yes | Timestamp of routing failure determination | D&A OS v1.2 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** Missing zone_id or connection_id -> reject. failure_reason not in enum -> reject.
13. **Replay notes:** FACT. Reconstruct routing failure state. P86 counter in Visibility OS resets per zone per cycle.
14. **Version notes:** event_version = 1.
15. **Source references:** D&A OS v1.2, Visibility OS v1.1 P86

---

#### EVENT: ALLOC_STATE_ZONE_SUPPLY

1. **Event name:** `ALLOC_STATE_ZONE_SUPPLY`
2. **Authoritative emitter:** DAS
3. **Event class:** FACT
4. **Source OS:** Demand & Allocation OS v1.4
5. **Consumers:** XS, CCS (required), projection layer (non-required)
6. **Entity scope:** zone
7. **Partition key:** zone_id

**Glue Schema ID:** `wiom.ALLOC_STATE_ZONE_SUPPLY.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `zone_id` | String | Yes | Zone being reported | D&A OS v1.2 |
| `supply_state` | Enum: ADEQUATE / CONSTRAINED / CRITICAL / NO_SUPPLY | Yes | Current routing supply state for this zone | D&A OS v1.2, Capacity OS v1.1 |
| `eligible_csp_count` | Integer | Yes | Count of CSPs currently eligible for routing in this zone | D&A OS v1.2 |
| `active_connection_count` | Integer | Yes | Active connections in zone at time of signal | D&A OS v1.2, Runtime Architecture RM-02a |
| `cycle_id` | String | Yes | Allocation cycle this supply state applies to | D&A OS v1.2 |
| `assessed_at` | ISO-8601 UTC | Yes | Timestamp of supply assessment | D&A OS v1.2 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** eligible_csp_count < 0 -> reject. supply_state not in enum -> reject.
13. **Replay notes:** FACT. Reconstruct zone supply state per cycle. active_connection_count is DAS's derived view, not an independent count.
14. **Version notes:** event_version = 1.
15. **Source references:** D&A OS v1.2, Capacity OS v1.1, Runtime Architecture RM-02a

---

#### EVENT: DECLINE_PATTERN

1. **Event name:** `DECLINE_PATTERN`
2. **Authoritative emitter:** DAS
3. **Event class:** FACT
4. **Source OS:** Demand & Allocation OS v1.4
5. **Consumers:** QS, ES (pattern-based enforcement input), projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.DECLINE_PATTERN.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `csp_id` | String | Yes | CSP exhibiting the decline pattern | D&A OS v1.2 |
| `zone_id` | String | Yes | Zone in which pattern was detected | D&A OS v1.2 |
| `pattern_type` | Enum | Yes | Type of decline pattern detected -- enum defined by D&A OS | D&A OS v1.2 |
| `decline_count` | Integer | Yes | Count of declines in the measurement window | D&A OS v1.2 |
| `measurement_window` | String | Yes | Period over which pattern was measured (cycle reference) | D&A OS v1.2 |
| `detected_at` | ISO-8601 UTC | Yes | Timestamp of pattern detection | D&A OS v1.2 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** decline_count < 1 -> reject. Missing zone_id -> reject.
13. **Replay notes:** FACT. Reconstruct CSP decline pattern state per zone.
14. **Version notes:** event_version = 1.
15. **Source references:** D&A OS v1.2, Appendix A Section A.3

---

### 3.3 Quality OS (QS)

**Service:** Quality Service (QS)
**OS:** Quality OS v1.10 (LOCKED)
**Events:** 3 (3 Facts)

---

#### EVENT: QUAL_STATE_AT_RISK

1. **Event name:** `QUAL_STATE_AT_RISK`
2. **Authoritative emitter:** QS
3. **Event class:** FACT
4. **Source OS:** Quality OS v1.9
5. **Consumers:** ES (required), DAS (required), CIS (required), XS, projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.QUAL_STATE_AT_RISK.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `csp_id` | String | Yes | CSP whose quality state is AT_RISK | Quality OS v1.6 Section 7 |
| `zone_id` | String | Yes | Zone in which quality assessment applies | Quality OS v1.6 Section 7 |
| `sla_domain` | Enum: INSTALLATION_INTEGRITY / SERVICE_RESOLUTION / SERVICE_STABILITY / COMPLAINT_EXPERIENCE | Yes | SLA domain triggering AT_RISK state | Quality OS v1.6 Section 2 |
| `measurement_cycle` | String | Yes | Cycle reference for this assessment | Quality OS v1.6 Section 7 |
| `assessed_at` | ISO-8601 UTC | Yes | Timestamp of quality assessment | Quality OS v1.6 Section 7 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** sla_domain not in enum -> reject. Missing measurement_cycle -> reject.
13. **Replay notes:** FACT. Reconstruct quality state. Methodology parameters SUPPRESSED per Visibility OS v1.1 INV-VIS-06.
14. **Version notes:** event_version = 1.
15. **Source references:** Quality OS v1.6 Section 2, Section 7, Visibility OS v1.1 INV-VIS-06

---

#### EVENT: QUAL_STATE_NON_COMPLIANT

1. **Event name:** `QUAL_STATE_NON_COMPLIANT`
2. **Authoritative emitter:** QS
3. **Event class:** FACT
4. **Source OS:** Quality OS v1.9
5. **Consumers:** ES (required), DAS (required), CIS (required), CCS, projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.QUAL_STATE_NON_COMPLIANT.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `csp_id` | String | Yes | CSP in NON_COMPLIANT state | Quality OS v1.6 Section 7 |
| `zone_id` | String | Yes | Zone of assessment | Quality OS v1.6 Section 7 |
| `sla_domain` | Enum: INSTALLATION_INTEGRITY / SERVICE_RESOLUTION / SERVICE_STABILITY / COMPLAINT_EXPERIENCE | Yes | SLA domain triggering NON_COMPLIANT state | Quality OS v1.6 Section 2 |
| `prior_state` | Enum: AT_RISK / COMPLIANT | Yes | Quality state immediately before NON_COMPLIANT | Quality OS v1.6 Section 7 |
| `measurement_cycle` | String | Yes | Cycle reference | Quality OS v1.6 Section 7 |
| `assessed_at` | ISO-8601 UTC | Yes | Timestamp of assessment | Quality OS v1.6 Section 7 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** prior_state = NON_COMPLIANT -> reject (not a new state change). sla_domain not in enum -> reject.
13. **Replay notes:** FACT. Reconstruct NON_COMPLIANT state. Methodology suppressed per Visibility OS v1.1 INV-VIS-06.
14. **Version notes:** event_version = 1.
15. **Source references:** Quality OS v1.6 Section 2, Section 7, Visibility OS v1.1 INV-VIS-06

---

#### EVENT: QUAL_STATE_COMPLIANT

1. **Event name:** `QUAL_STATE_COMPLIANT`
2. **Authoritative emitter:** QS
3. **Event class:** FACT
4. **Source OS:** Quality OS v1.9
5. **Consumers:** projection layer (non-required), ES (advisory), CIS (req — recovery progress tracking)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.QUAL_STATE_COMPLIANT.v1`
8. **Trigger:** Emitted at the end of a measurement cycle when a CSP's quality state transitions from AT_RISK or NON_COMPLIANT to COMPLIANT. Not emitted for domains that were already COMPLIANT.

9. **Payload fields:**

| Field | Type | Required | Source | Notes |
|---|---|---|---|---|
| `csp_id` | String | Yes | Quality OS SLAStateStore | CSP returning to compliant state |
| `zone_id` | String | Yes | Quality OS SLAStateStore | Zone of assessment |
| `sla_domain` | Enum: INSTALLATION_INTEGRITY / SERVICE_RESOLUTION / SERVICE_STABILITY / COMPLAINT_EXPERIENCE | Yes | Quality OS v1.7 Section 2 | SLA domain for which COMPLIANT is asserted |
| `measurement_cycle` | String | Yes | Quality OS cycle clock | Cycle in which COMPLIANT state is assessed |
| `prior_state` | Enum: AT_RISK / NON_COMPLIANT | Yes | Quality OS SLAStateStore | Quality state in the immediately prior cycle |
| `compliant_since` | ISO-8601 UTC | Yes | Quality OS assessment | Timestamp of COMPLIANT assessment for this cycle |
| `assessed_at` | ISO-8601 UTC | Yes | Quality OS assessment | Timestamp of event emission |

10. **Suppression rules:** R1 sees outcome state only (COMPLIANT). Methodology suppressed per Visibility OS INV-VIS-06.
11. **Idempotency key:** event_id
12. **Replay notes:** FACT. Reconstruct quality state by replaying all QUAL_STATE_* events in cycle order for a given (csp_id, sla_domain). Final state = most recent QUAL_STATE_* event.
13. **Source references:** Quality OS v1.7, Runtime Architecture RM-06, Visibility OS v1.1 INV-VIS-06

---

### 3.4 Exit OS (XS)

**Service:** Exit Service (XS)
**OS:** Exit OS v1.6 (LOCKED)
**Note:** All original Exit OS events are Commands. Per Runtime Architecture EC-02 and EC-05: Commands must not be re-executed during replay.
**Events:** 4 Commands + 3 Facts (from v2.7 BDN additions)

---

#### EVENT: SYSTEM_DEACTIVATION

1. **Event name:** `SYSTEM_DEACTIVATION`
2. **Authoritative emitter:** XS (Exit OS)
3. **Event class:** COMMAND
4. **Source OS:** Exit OS v1.6
5. **Consumers:** CLS (sole consumer -- triggers PENDING_DEACTIVATION)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.SYSTEM_DEACTIVATION.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `connection_id` | UUID | Yes | Target connection for deactivation | Exit OS v1.6 Section 7.2 AMT-07 |
| `exit_csp_id` | UUID | Yes | CSP whose exit triggered this deactivation | Exit OS v1.6 Section 7.2 |
| `trigger_reference_id` | UUID | Yes | UUID pointing to the Exit OS exit state machine record | Exit OS v1.6 Section 7.2 |
| `exit_state` | Enum: S0/S1/S2/S3/S4/S5/S6 | Yes | Exit state at which deactivation decision occurred | Exit OS v1.6 Section 7.2 |
| `deactivation_reason` | Enum: EXIT_REALLOCATION_FAILURE / ENFORCEMENT_TERMINAL_ACTION / ZONE_SUPPLY_EXHAUSTED | Yes | Scenario A (reallocation failed), Scenario B (B2 integrity termination), or U2 zone inactive (Exit OS v1.7 §4.11, BDN-EX-04) | Exit OS v1.7 Section 7.2 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** Missing trigger_reference_id -> reject. Batch events (multiple connection_ids) -> reject -- one event per connection_id. Non-terminal connection state required.
13. **Replay notes:** COMMAND. Per Runtime Architecture EC-02a: do not re-execute during replay. Check idempotency key.
14. **Version notes:** event_version = 1.
15. **Source references:** Exit OS v1.6 Section 7.2, Runtime Architecture EC-02a, EC-05

---

#### EVENT: EXIT_TRIGGER_USER_STATE_CHANGE

1. **Event name:** `EXIT_TRIGGER_USER_STATE_CHANGE`
2. **Authoritative emitter:** XS
3. **Event class:** COMMAND
4. **Source OS:** Exit OS v1.6
5. **Consumers:** CLS (required), projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.EXIT_TRIGGER_USER_STATE_CHANGE.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `csp_id` | UUID | Yes | CSP in exit process | Exit OS v1.6 Section 7.2 |
| `exit_state` | Enum: S3 / S4 | Yes | Exit state triggering user state update | Exit OS v1.6 Section 7.2 |
| `user_state` | Enum: U0 / U1 / U2 | Yes | U0 = continuing; U1 = responsibility changing; U2 = temporarily unavailable | Exit OS v1.6 Section 7.2 |
| `trigger_reference_id` | UUID | Yes | Exit OS state machine record for traceability | Exit OS v1.6 Section 7.2 |
| `triggered_at` | ISO-8601 UTC | Yes | Timestamp of trigger emission | Exit OS v1.6 Section 7.2 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** exit_state not S3 or S4 -> reject. user_state not in enum -> reject.
13. **Replay notes:** COMMAND. Discard on replay if downstream Fact already exists. Do not re-execute.
14. **Version notes:** event_version = 1.
15. **Source references:** Exit OS v1.6 Section 7.2

---

#### EVENT: EXIT_TRIGGER_UPSIDE_PAUSE

1. **Event name:** `EXIT_TRIGGER_UPSIDE_PAUSE`
2. **Authoritative emitter:** XS
3. **Event class:** COMMAND
4. **Source OS:** Exit OS v1.6
5. **Consumers:** CS
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.EXIT_TRIGGER_UPSIDE_PAUSE.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose upside eligibility is being paused | Exit OS v1.6 Section 7.2 |
| `trigger_reason` | Enum: R2_DETECTION / S3_ENTRY | Yes | R2 = immediate pause; S3_ENTRY = non-R2 exit at S3 | Exit OS v1.6 Section 7.2 |
| `exit_state` | Enum (S0-S6) | Yes | Exit state at time of upside pause trigger | Exit OS v1.6 Section 7.2 |
| `trigger_reference_id` | UUID | Yes | Exit OS state machine record | Exit OS v1.6 Section 7.2 |
| `triggered_at` | ISO-8601 UTC | Yes | Timestamp | Exit OS v1.6 Section 7.2 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** Missing trigger_reason -> reject. Missing trigger_reference_id -> reject.
13. **Replay notes:** COMMAND. Discard if CS has already recorded upside pause for this csp_id + trigger_reference_id.
14. **Version notes:** event_version = 1.
15. **Source references:** Exit OS v1.6 Section 7.2

---

#### EVENT: EXIT_TRIGGER_SETTLEMENT

1. **Event name:** `EXIT_TRIGGER_SETTLEMENT`
2. **Authoritative emitter:** XS
3. **Event class:** COMMAND
4. **Source OS:** Exit OS v1.6
5. **Consumers:** CS, PS
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.EXIT_TRIGGER_SETTLEMENT.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `csp_id` | UUID | Yes | CSP entering final settlement | Exit OS v1.6 Section 7.2 |
| `exit_state` | Enum: S5 | Yes | Fixed: S5 -- settlement triggers only at S5 entry | Exit OS v1.6 Section 7.2 |
| `settlement_type` | Enum: TRANCHE_1 / TRANCHE_2 | Yes | TRANCHE_1 = base + eligible upside at S5; TRANCHE_2 = deposit reconciliation after custody | Exit OS v1.6 Section 7.2 |
| `trigger_reference_id` | UUID | Yes | Exit OS state machine record | Exit OS v1.6 Section 7.2 |
| `triggered_at` | ISO-8601 UTC | Yes | Timestamp of settlement trigger | Exit OS v1.6 Section 7.2 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** exit_state != S5 -> reject. settlement_type not in enum -> reject. Missing trigger_reference_id -> reject.
13. **Replay notes:** COMMAND. Per EC-05: settlement execution must not trigger on this Command alone. Discard on replay if settlement Fact already exists.
14. **Version notes:** event_version = 1.
15. **Source references:** Exit OS v1.6 Section 7.2, Runtime Architecture EC-05

---

#### EVENT: EXIT_ABORTED

1. **Event name:** `EXIT_ABORTED`
2. **Authoritative emitter:** XS (Exit Service)
3. **Event class:** FACT
4. **Source:** BDN-EX-01
5. **Consumers:** DAS (release holds), projection layer (non-required), CCS
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.EXIT_ABORTED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose exit was aborted |
| `exit_state_at_abort` | Enum: S1/S2/S3 | Yes | State at time of abort. Must be < S4. |
| `abort_reason` | Enum: ENFORCEMENT_CLEARED / CSP_REQUESTED | Yes | Reason for abort. ENFORCEMENT_CLEARED = enforcement recovery. CSP_REQUESTED = CSP-initiated abort per Exit OS v1.7 §4.7. |
| `enforcement_posture_at_abort` | String | Yes | ACTIVE (posture that triggered abort) |
| `aborted_at` | ISO-8601 UTC | Yes | Timestamp |

**Governance:** Exit abort permitted only before S4. S4+ is irreversible. INV-EX-NEW (BDN-EX-01).

---

#### EVENT: REALLOCATION_TIMEOUT_REACHED

1. **Event name:** `REALLOCATION_TIMEOUT_REACHED`
2. **Authoritative emitter:** XS
3. **Event class:** FACT
4. **Source:** BDN-EX-03
5. **Consumers:** DAS (stop reallocation attempts), projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.REALLOCATION_TIMEOUT_REACHED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | Exiting CSP |
| `connections_reassigned` | Integer | Yes | Successfully reassigned before timeout |
| `connections_remaining` | Integer | Yes | Not reassigned -- will receive SYSTEM_DEACTIVATION |
| `timeout_duration` | Integer | Yes | P132 value at time of timeout |
| `timed_out_at` | ISO-8601 UTC | Yes | |

---

#### EVENT: EXIT_INITIATED

1. **Event name:** `EXIT_INITIATED`
2. **Authoritative emitter:** XS (Exit Service)
3. **Event class:** FACT
4. **Source:** Team Audit Response, Session 4
5. **Consumers:** DAS (routing holds), CS (settlement prep), ACS (retrieval trigger), CCS (coverage recompute), CIS (req — voluntary exit during intervention terminates CI), projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.EXIT_INITIATED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | Unique identifier of the CSP initiating or subject to exit |
| `exit_type` | Enum (VOLUNTARY / B1 / B2) | Yes | Classification of exit pathway |
| `exit_reason_code` | String | Yes | Coded reason for exit initiation |
| `trigger_source` | String | Yes | System or actor that triggered the exit (e.g., CSP request, system rule) |
| `initiated_at` | ISO-8601 UTC | Yes | Timestamp when exit was initiated |

---

#### EVENT: EXIT_STAGE_CHANGED

1. **Event name:** `EXIT_STAGE_CHANGED`
2. **Authoritative emitter:** XS
3. **Event class:** FACT
4. **Source:** Team Audit Response, Session 4
5. **Consumers:** CS (required), DAS (required), ACS (required), projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.EXIT_STAGE_CHANGED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | Unique identifier of the CSP whose exit stage changed |
| `previous_stage` | Enum (S0 / S1 / S2 / S3 / S4 / S5 / S6) | Yes | Exit stage before the transition |
| `new_stage` | Enum (S0 / S1 / S2 / S3 / S4 / S5 / S6) | Yes | Exit stage after the transition |
| `stage_reason` | String | Yes | Reason or condition that triggered the stage transition |
| `transitioned_at` | ISO-8601 UTC | Yes | Timestamp when the stage transition occurred |

**Governance:** Downstream contracts must declare which stages they consume. Open-ended subscription is not permitted.

---

#### EVENT: EXIT_COMPLETED

1. **Event name:** `EXIT_COMPLETED`
2. **Authoritative emitter:** XS
3. **Event class:** FACT
4. **Source:** Team Audit Response, Session 4
5. **Consumers:** DAS (required), CS (required), ACS (required), CCS (required), ONB, projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.EXIT_COMPLETED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | Unique identifier of the CSP whose exit completed |
| `exit_type` | Enum (VOLUNTARY / B1 / B2) | Yes | Classification of exit pathway |
| `exit_reason_code` | String | Yes | Coded reason for the exit |
| `risk_state_at_exit` | String | Yes | CSP risk classification at the time of exit completion |
| `integrity_flag` | Boolean | Yes | Whether integrity violations were recorded during exit |
| `fpv_types` | Array[String] | Yes | List of FPV (Final Payout Voucher) types issued |
| `exit_financial_status` | Enum (CLEAN / RESIDUAL_DUE / WRITTEN_OFF) | Yes | Financial settlement status at exit completion |
| `exclusion_flags` | Array[String] | Conditional | Present when exit involves integrity violations (e.g., VIO-04, VIO-08). Immutable historical snapshot at exit-complete time. Never revised retroactively |
| `completed_at` | ISO-8601 UTC | Yes | Timestamp when exit was completed |

**Governance:** Terminal. exit_metadata package consumed by Onboarding Service for re-entry evaluation per BDN-EX-02.

---

### 3.5 Capacity & Coverage OS (CCS)

**Service:** Capacity & Coverage Service (CCS)
**OS:** Capacity & Coverage OS v1.4 (LOCKED)
**Events:** 7 (base) + 14 (BDN v2.6/v2.7) + 1 (CCS Step 1) = 22

---

#### EVENT: COVERAGE_STATE_ALTERNATE_AVAILABLE

1. **Event name:** `COVERAGE_STATE_ALTERNATE_AVAILABLE`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Source OS:** Capacity & Coverage OS v1.1
5. **Consumers:** XS (S4 gate condition 3), projection layer (non-required)
6. **Entity scope:** zone
7. **Partition key:** zone_id

**Glue Schema ID:** `wiom.COVERAGE_STATE_ALTERNATE_AVAILABLE.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `zone_id` | String | Yes | Zone being assessed | Capacity OS v1.1 Section 2.10 |
| `exiting_csp_id` | UUID | Yes | CSP whose exit triggered this assessment | Capacity OS v1.1 Section 2.10 |
| `coverage_state` | Boolean | Yes | TRUE = alternate supply exists meeting P67 threshold | Capacity OS v1.1 Section 2.10, INV-CCO-14 |
| `aggregate_headroom` | Integer | Yes | Sum of (P46 - active connections) across eligible CSPs excluding exiting CSP | Capacity OS v1.1 Section 2.10 |
| `eligible_csp_count` | Integer | Yes | Count of eligible CSPs excluding exiting CSP | Capacity OS v1.1 Section 2.10 |
| `assessed_at` | ISO-8601 UTC | Yes | Timestamp of on-demand computation | Capacity OS v1.1 Section 2.10 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** coverage_state absent -> reject. aggregate_headroom < 0 -> reject.
13. **Replay notes:** FACT. Computed on-demand -- not pre-cached. assessed_at reflects original computation time.
14. **Version notes:** event_version = 1.
15. **Source references:** Capacity OS v1.1 Section 2.10, INV-CCO-14, P67

---

#### EVENT: ZONE_REDUNDANCY_PRESSURE

1. **Event name:** `ZONE_REDUNDANCY_PRESSURE`
2. **Authoritative emitter:** CCS
3. **Event class:** PROJECTION
4. **Source OS:** Capacity & Coverage OS v1.1
5. **Consumers:** DAS (Tier 1 advisory), projection layer (non-required) (ZONE_HEALTH_VIEW -- R2, R3)
6. **Entity scope:** zone
7. **Partition key:** zone_id

**Glue Schema ID:** `wiom.ZONE_REDUNDANCY_PRESSURE.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `zone_id` | String | Yes | Zone under redundancy pressure | Capacity OS v1.1 Section 2.9 (Tier 1) |
| `dominant_csp_id` | UUID | Yes | CSP holding disproportionate zone share | Capacity OS v1.1 Section 2.9 |
| `dominant_share_pct` | Decimal | Yes | Dominant CSP's share of active connections in zone (%) | Capacity OS v1.1 Section 2.9 |
| `cycle_id` | String | Yes | Allocation cycle this assessment applies to | Capacity OS v1.1 Section 2.9 |
| `assessed_at` | ISO-8601 UTC | Yes | Timestamp of assessment | Capacity OS v1.1 Section 2.9 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** dominant_share_pct <= 0 or > 100 -> reject.
13. **Replay notes:** PROJECTION. Advisory signal -- does not mutate OS state. dominant_csp_id suppressed from R1 per Visibility OS v1.1 Section 4.3.
14. **Version notes:** event_version = 1.
15. **Source references:** Capacity OS v1.1 Section 2.9 (Tier 1), Visibility OS v1.1 Section 4.3

---

#### EVENT: ZONE_REDUNDANCY_CRITICAL

1. **Event name:** `ZONE_REDUNDANCY_CRITICAL`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Source OS:** Capacity & Coverage OS v1.1
5. **Consumers:** DAS (Tier 2 binding remediation obligation), projection layer (non-required) (OPERATIONAL_ALERTS_VIEW -- R2)
6. **Entity scope:** zone
7. **Partition key:** zone_id

**Glue Schema ID:** `wiom.ZONE_REDUNDANCY_CRITICAL.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `zone_id` | String | Yes | Zone with critical redundancy failure | Capacity OS v1.1 Section 2.9 (Tier 2) |
| `dominant_csp_id` | UUID | Yes | CSP whose dominance triggers Tier 2 | Capacity OS v1.1 Section 2.9 |
| `dominant_share_pct` | Decimal | Yes | Share % at time of Tier 2 trigger | Capacity OS v1.1 Section 2.9 |
| `remediation_deadline_cycle` | String | Yes | Cycle by which remediation plan must be submitted (P66) | Capacity OS v1.1 INV-CCO-08, P66 |
| `cycle_id` | String | Yes | Current cycle at trigger | Capacity OS v1.1 Section 2.9 |
| `triggered_at` | ISO-8601 UTC | Yes | Timestamp of Tier 2 trigger | Capacity OS v1.1 Section 2.9 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** Missing remediation_deadline_cycle -> reject (binding obligation requires deadline).
13. **Replay notes:** FACT. Binding remediation obligation. INV-CCO-08: if deadline exceeded, STRUCTURAL_NON_COMPLIANCE emitted.
14. **Version notes:** event_version = 1.
15. **Source references:** Capacity OS v1.1 Section 2.9 (Tier 2), INV-CCO-08, P66

---

#### EVENT: CSP_ZONE_ELIGIBILITY

1. **Event name:** `CSP_ZONE_ELIGIBILITY`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Source OS:** Capacity & Coverage OS v1.1
5. **Consumers:** DAS (routing gate), projection layer (non-required) (ZONE_HEALTH_VIEW -- R2 only)
6. **Entity scope:** zone
7. **Partition key:** zone_id

**Glue Schema ID:** `wiom.CSP_ZONE_ELIGIBILITY.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose eligibility changed | Capacity OS v1.1 Section 2.8, Section 7.2 |
| `zone_id` | String | Yes | Zone for which eligibility applies -- also the partition key | Capacity OS v1.1 Section 2.8 |
| `eligibility_state` | Enum: AUTHORIZED / SUSPENDED / REVOKED | Yes | New eligibility state | Capacity OS v1.1 Section 7.2 |
| `previous_eligibility_state` | Enum: AUTHORIZED / SUSPENDED / REVOKED | Yes | Prior state | Capacity OS v1.1 Section 2.8 |
| `effective_cycle` | String | Yes | Cycle from which eligibility state takes effect | Capacity OS v1.1 Section 7.2 |
| `changed_at` | ISO-8601 UTC | Yes | Timestamp of eligibility determination | Capacity OS v1.1 Section 2.8 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** eligibility_state = previous_eligibility_state -> reject. eligibility_state not in enum -> reject.
13. **Replay notes:** FACT. Reconstruct CSP-zone eligibility state. DAS sets INELIGIBLE_CAPACITY on REVOKED.
14. **Version notes:** event_version = 1.
15. **Source references:** Capacity OS v1.1 Section 2.8, Section 7.2

---

#### EVENT: ZONE_DEFINITION

1. **Event name:** `ZONE_DEFINITION`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Source OS:** Capacity & Coverage OS v1.1
5. **Consumers:** DAS, XS, projection layer (non-required) (internal ops -- R2)
6. **Entity scope:** zone
7. **Partition key:** zone_id

**Glue Schema ID:** `wiom.ZONE_DEFINITION.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `zone_id` | String | Yes | Zone being defined or updated | Capacity OS v1.1 Section 7.2 |
| `zone_version` | Integer | Yes | Version of zone definition. Increments on each change. | Capacity OS v1.1 Section 7.2 |
| `zone_status` | Enum: ACTIVE / RETIRED | Yes | Whether zone is operational | Capacity OS v1.1 Section 7.2 |
| `effective_cycle` | String | Yes | Cycle from which this definition takes effect | Capacity OS v1.1 Section 7.2 |
| `defined_at` | ISO-8601 UTC | Yes | Timestamp of definition event | Capacity OS v1.1 Section 7.2 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** zone_version < 1 -> reject. zone_status not in enum -> reject.
13. **Replay notes:** FACT. Active allocations continue under prior zone_version until propagation.
14. **Version notes:** event_version = 1.
15. **Source references:** Capacity OS v1.1 Section 7.2

---

#### EVENT: ZONE_CLASSIFICATION

1. **Event name:** `ZONE_CLASSIFICATION`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Source OS:** Capacity & Coverage OS v1.1
5. **Consumers:** DAS (P59 multiplier for INV-DAO-16), projection layer (non-required) (R2)
6. **Entity scope:** zone
7. **Partition key:** zone_id

**Glue Schema ID:** `wiom.ZONE_CLASSIFICATION.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `zone_id` | String | Yes | Zone being classified | Capacity OS v1.1 Section 7.2 |
| `classification` | Enum: ZC-A / ZC-B / ZC-C | Yes | Zone classification tier | Capacity OS v1.1 Section 7.2 |
| `previous_classification` | Enum: ZC-A / ZC-B / ZC-C | Yes | Prior classification | Capacity OS v1.1 Section 7.2 |
| `effective_cycle` | String | Yes | Cycle from which classification applies | Capacity OS v1.1 Section 7.2 |
| `classified_at` | ISO-8601 UTC | Yes | Timestamp | Capacity OS v1.1 Section 7.2 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** classification = previous_classification -> reject. classification not in enum -> reject.
13. **Replay notes:** FACT. P59 multiplier in DAS applies from effective_cycle.
14. **Version notes:** event_version = 1.
15. **Source references:** Capacity OS v1.1 Section 7.2, P59, P72

---

#### EVENT: ZONE_SUPPLY_PRESSURE

1. **Event name:** `ZONE_SUPPLY_PRESSURE`
2. **Authoritative emitter:** CCS
3. **Event class:** PROJECTION
4. **Source OS:** Capacity & Coverage OS v1.1
5. **Consumers:** DAS, projection layer (non-required) (ZONE_HEALTH_VIEW -- R2, STRATEGY_AGGREGATE_VIEW -- R3)
6. **Entity scope:** zone
7. **Partition key:** zone_id

**Glue Schema ID:** `wiom.ZONE_SUPPLY_PRESSURE.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `zone_id` | String | Yes | Zone with supply pressure | Capacity OS v1.1 Section 2.9, Section 7.2 |
| `severity` | Enum: ADVISORY / CRITICAL | Yes | ADVISORY = thinning supply; CRITICAL = zero supply or all CSPs at cap | Capacity OS v1.1 Section 7.2 |
| `gap_type` | Enum: DEMAND_EXCEEDS_SUPPLY / ALL_CSP_AT_CAP / NO_ELIGIBLE_CSP | Yes | Structural nature of supply gap | Capacity OS v1.1 Section 7.2 |
| `remediation_attempted` | Boolean | Yes | Whether this OS attempted remediation before emitting | Capacity OS v1.1 Section 7.2 |
| `failure_reason` | String | Conditional | Required when remediation_attempted = true | Capacity OS v1.1 Section 7.2 |
| `assessed_at` | ISO-8601 UTC | Yes | Timestamp of supply pressure assessment | Capacity OS v1.1 Section 7.2 |

10. **Required fields:** zone_id, severity, gap_type, remediation_attempted, assessed_at
11. **Optional fields:** failure_reason (required when remediation_attempted = true)
12. **Validation failures:** severity not in enum -> reject. remediation_attempted = true with absent failure_reason -> reject. gap_type not in enum -> reject.
13. **Replay notes:** PROJECTION. Advisory signal to strategy layer. Does not bind downstream services.
14. **Version notes:** event_version = 1.
15. **Source references:** Capacity OS v1.1 Section 7.2

---

#### EVENT: ZONE_INACTIVE_DECLARED

1. **Event name:** `ZONE_INACTIVE_DECLARED`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Source:** BDN-EX-04
5. **Consumers:** DAS (required), projection layer (non-required)

**Glue Schema ID:** `wiom.ZONE_INACTIVE_DECLARED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Unique identifier of the zone declared inactive |
| `declared_at` | ISO-8601 UTC | Yes | Timestamp when zone was declared inactive |
| `reason` | Enum (ZERO_CSP_ZERO_PIPELINE) | Yes | Reason for inactivity declaration |
| `persistence_cycles` | Integer | Yes | Number of cycles the inactive condition has persisted |

---

#### EVENT: ZONE_INACTIVE_REVERSED

1. **Event name:** `ZONE_INACTIVE_REVERSED`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Source:** BDN-EX-04
5. **Consumers:** DAS (required), projection layer (non-required)

**Glue Schema ID:** `wiom.ZONE_INACTIVE_REVERSED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Unique identifier of the zone whose inactive status was reversed |
| `reversed_at` | ISO-8601 UTC | Yes | Timestamp when inactive status was reversed |
| `reversal_reason` | Enum (CSP_ONBOARDED / PIPELINE_DETECTED) | Yes | Condition that triggered the reversal |

---

#### EVENT: CAPACITY_BREACH_CRITICAL

1. **Event name:** `CAPACITY_BREACH_CRITICAL`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Source:** BDN-CA-02
5. **Consumers:** DAS (required), projection layer (non-required)

**Glue Schema ID:** `wiom.CAPACITY_BREACH_CRITICAL.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Zone in which the capacity breach occurred |
| `csp_id` | UUID | Yes | CSP that breached the capacity cap |
| `breach_duration_days` | Integer | Yes | Number of days the breach has persisted |
| `cap_value` | Integer | Yes | The capacity cap that was breached |
| `current_count` | Integer | Yes | Current connection count exceeding the cap |
| `forced_stop_at` | ISO-8601 UTC | Yes | Timestamp when forced allocation stop was applied |

**Governance:** On emission, DAS must stop ALL allocation to the over-cap CSP in that zone including continuity. System accepts service vacuum.

---

#### EVENT: ZONE_CAPACITY_DEFICIT_CONFIRMED

1. **Event name:** `ZONE_CAPACITY_DEFICIT_CONFIRMED`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Source:** BDN-DA-02

**Glue Schema ID:** `wiom.ZONE_CAPACITY_DEFICIT_CONFIRMED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Zone for which capacity deficit was confirmed |
| `supply_actions_initiated` | Array[String] | Yes | List of supply-side actions initiated to address the deficit |
| `confirmed_at` | ISO-8601 UTC | Yes | Timestamp when the deficit was confirmed |

---

#### EVENT: ZONE_SUPPLY_RECOVERY_DETECTED

1. **Event name:** `ZONE_SUPPLY_RECOVERY_DETECTED`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Source:** BDN-DA-02

**Glue Schema ID:** `wiom.ZONE_SUPPLY_RECOVERY_DETECTED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Zone in which supply recovery was detected |
| `new_eligible_count` | Integer | Yes | Updated count of eligible CSPs in the zone after recovery |
| `recovery_source` | Enum (CSP_ONBOARDED / CSP_RECOVERED) | Yes | Source of the supply recovery |
| `detected_at` | ISO-8601 UTC | Yes | Timestamp when the recovery was detected |

---

#### EVENT: COVERAGE_SHRUNK

1. **Event name:** `COVERAGE_SHRUNK`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Source:** BDN-CA-04

**Glue Schema ID:** `wiom.COVERAGE_SHRUNK.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Zone in which coverage shrinkage occurred |
| `csp_id` | UUID | Yes | CSP whose coverage was reduced |
| `previous_coverage` | Integer | Yes | Coverage level before shrinkage |
| `new_coverage` | Integer | Yes | Coverage level after shrinkage |
| `shrink_reason` | String | Yes | Reason for the coverage reduction |
| `shrunk_at` | ISO-8601 UTC | Yes | Timestamp when coverage shrinkage was recorded |

---

#### EVENT: COVERAGE_RESTORED

1. **Event name:** `COVERAGE_RESTORED`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Source:** BDN-CA-04

**Glue Schema ID:** `wiom.COVERAGE_RESTORED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Zone in which coverage was restored |
| `csp_id` | UUID | Yes | CSP whose coverage was restored |
| `previous_coverage` | Integer | Yes | Coverage level before restoration |
| `restored_coverage` | Integer | Yes | Coverage level after restoration |
| `restored_at` | ISO-8601 UTC | Yes | Timestamp when coverage restoration was recorded |

---

#### EVENT: ZONE_SUPPLY_DEFICIT_PERSISTING

1. **Event name:** `ZONE_SUPPLY_DEFICIT_PERSISTING`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Source:** DEC-CAP-05

**Glue Schema ID:** `wiom.ZONE_SUPPLY_DEFICIT_PERSISTING.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Zone experiencing the persisting supply deficit |
| `deficit_duration` | Integer | Yes | Number of cycles the deficit has persisted |
| `target_slo` | String | Yes | Target SLO reference (P151) against which deficit is measured |
| `persisting_at` | ISO-8601 UTC | Yes | Timestamp when the persisting deficit was assessed |

---

#### EVENT: CROSS_ZONE_DIRECTIVE

1. **Event name:** `CROSS_ZONE_DIRECTIVE`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Consumers:** DAS (routing override), projection layer (non-required)
5. **Entity scope:** zone
6. **Partition key:** zone_id

**Glue Schema ID:** `wiom.CROSS_ZONE_DIRECTIVE.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `source_zone_id` | String | Yes | Zone from which CSPs may be redirected |
| `target_zone_id` | String | Yes | Zone to which CSPs are directed for coverage |
| `eligible_csps` | Array[UUID] | Yes | List of CSP identifiers eligible for the cross-zone directive |
| `validity_period` | String | Yes | Time window during which the directive remains active |
| `directive_reason` | String | Yes | Reason for issuing the cross-zone directive |
| `issued_at` | ISO-8601 UTC | Yes | Timestamp when the directive was issued |

---

#### EVENT: ZONE_VIABILITY

1. **Event name:** `ZONE_VIABILITY`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Consumers:** XS, projection layer (non-required)
5. **Entity scope:** zone
6. **Partition key:** zone_id

**Glue Schema ID:** `wiom.ZONE_VIABILITY.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Zone being assessed for viability |
| `viability_indicators` | Object | Yes | Composite viability metrics: `demand_supply_ratio`, `csp_health`, `coverage_ratio` |
| `assessed_at` | ISO-8601 UTC | Yes | Timestamp when viability was assessed |

---

#### EVENT: ZONE_CAPACITY_SATURATION

1. **Event name:** `ZONE_CAPACITY_SATURATION`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Consumers:** projection layer (non-required)
5. **Entity scope:** zone
6. **Partition key:** zone_id

**Glue Schema ID:** `wiom.ZONE_CAPACITY_SATURATION.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Zone assessed for capacity saturation |
| `saturation_level` | String | Yes | Saturation classification level |
| `current_utilization` | Integer | Yes | Current utilization count or percentage in the zone |
| `cap_headroom` | Integer | Yes | Remaining capacity headroom before cap is reached |
| `saturated_at` | ISO-8601 UTC | Yes | Timestamp when saturation was recorded |

---

#### EVENT: STRUCTURAL_NON_COMPLIANCE

1. **Event name:** `STRUCTURAL_NON_COMPLIANCE`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Consumers:** projection layer (non-required)
5. **Entity scope:** zone
6. **Partition key:** zone_id

**Glue Schema ID:** `wiom.STRUCTURAL_NON_COMPLIANCE.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Zone in structural non-compliance |
| `escalation_tier` | Integer | Yes | Current escalation tier of the non-compliance |
| `cycles_overdue` | Integer | Yes | Number of cycles the zone has been overdue |
| `remediation_deadline_ref` | String | Yes | Reference to remediation deadline parameter (P66) |
| `emitted_at` | ISO-8601 UTC | Yes | Timestamp when the non-compliance signal was emitted |

**Governance:** INV-CCO-08 -- governance failure signal when Tier 2 remediation deadline exceeded.

---

#### EVENT: ELIGIBILITY_INCONSISTENCY

1. **Event name:** `ELIGIBILITY_INCONSISTENCY`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Consumers:** DAS (required), projection layer (non-required)
5. **Entity scope:** csp
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.ELIGIBILITY_INCONSISTENCY.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP with the eligibility inconsistency |
| `zone_id` | String | Yes | Zone in which the inconsistency was detected |
| `inconsistency_type` | Enum (AUTHORIZED_NO_DEVICES) | Yes | Classification of the eligibility inconsistency |
| `detected_at` | ISO-8601 UTC | Yes | Timestamp when the inconsistency was detected |

---

#### EVENT: CAPACITY_CAP_UPDATED

1. **Event name:** `CAPACITY_CAP_UPDATED`
2. **Authoritative emitter:** CCS
3. **Event class:** FACT
4. **Consumers:** DAS (cap input), projection layer (non-required)
5. **Entity scope:** csp
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.CAPACITY_CAP_UPDATED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose capacity cap was updated |
| `zone_id` | String | Yes | Zone to which the capacity cap applies |
| `new_cap` | Integer | Yes | New capacity cap value |
| `previous_cap` | Integer | Yes | Previous capacity cap value |
| `trigger_reason` | Enum (EXPANSION / CONTRACTION / INITIAL) | Yes | Reason for the cap update |
| `effective_cycle` | String | Yes | Cycle from which the new cap takes effect |
| `updated_at` | ISO-8601 UTC | Yes | Timestamp when the cap was updated |

---

#### EVENT: ZONE_SUPPLY_ACTION_REQUIRED

1. **Event name:** `ZONE_SUPPLY_ACTION_REQUIRED`
2. **Authoritative emitter:** CCS (Capacity & Coverage Service)
3. **Event class:** FACT
4. **Entity scope:** zone
5. **Consumers:** NS5 (Strategy/Ops, required: false — not built in v1)
6. **Partition key:** zone_id

**Glue Schema ID:** `wiom.ZONE_SUPPLY_ACTION_REQUIRED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Zone requiring supply action |
| `severity` | Enum: PRESSURE / CRITICAL | Yes | Tier 1 advisory or Tier 2 binding |
| `gap_type` | Enum: CSP_COUNT / COVERAGE / CAPACITY | Yes | What kind of supply gap |
| `suggested_action_types` | Array[String] | No | Advisory: onboarding_push, acquisition, incentive, infra_enablement |
| `emitted_at` | ISO-8601 UTC | Yes | When signal was generated |

---

### 3.5a NS5 — Strategy & Operations Surface

**Service:** NS5 (strategy-ops-svc) — named system surface, not a service
**Constraint:** NS5 is not deployed in v1. Architectural interface only. May emit only ZONE_PIPELINE_STATUS. Consumption is via ops dashboard / manual process.
**Events:** 1 (1 Fact)

---

#### EVENT: ZONE_PIPELINE_STATUS

1. **Event name:** `ZONE_PIPELINE_STATUS`
2. **Authoritative emitter:** NS5 (Strategy/Ops)
3. **Event class:** FACT
4. **Entity scope:** zone
5. **Consumers:** CCS (required: false — NS5 not built in v1, event may never arrive)
6. **Partition key:** zone_id

**Glue Schema ID:** `wiom.ZONE_PIPELINE_STATUS.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Zone being reported on |
| `pipeline_present` | Boolean | Yes | Are new CSPs in onboarding pipeline? |
| `candidate_count` | Integer | Yes | Number of CSPs in pipeline (0 if none) |
| `last_activity_at` | ISO-8601 UTC | No | Last pipeline activity timestamp |
| `emitted_at` | ISO-8601 UTC | Yes | When status was generated |

---

### 3.6 RECHARGE_VALIDATOR

**Service:** RECHARGE_VALIDATOR (named system surface -- not a service)
**OS:** Connection Lifecycle OS v1.3 (governing surface)
**Constraint:** RECHARGE_VALIDATOR has no state store. It may only emit these two events. Any expansion requires a CL OS amendment.
**Events:** 2 (2 Facts)

---

#### EVENT: RECHARGE_EXPIRED

1. **Event name:** `RECHARGE_EXPIRED`
2. **Authoritative emitter:** RECHARGE_VALIDATOR
3. **Event class:** FACT
4. **Source OS:** Connection Lifecycle OS v1.2
5. **Consumers:** CLS (triggers ACTIVE to PAUSED)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.RECHARGE_EXPIRED.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `connection_id` | UUID | Yes | Connection whose recharge period expired | CL OS v1.1 Section 7.3 |
| `customer_id` | UUID | Yes | Customer associated with this connection | CL OS v1.1 Section 2.2 |
| `recharge_period_end` | ISO-8601 UTC | Yes | Timestamp when the recharge period ended | CL OS v1.1 Section 7.3 |
| `expired_at` | ISO-8601 UTC | Yes | Timestamp of expiry detection | CL OS v1.1 Section 7.3 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** If connection already PAUSED -- discard. If not ACTIVE -- reject. Missing recharge_period_end -> reject.
13. **Replay notes:** FACT. Reconstruct PAUSED state trigger. Idempotency key: event_id + connection_id.
14. **Version notes:** event_version = 1.
15. **Source references:** CL OS v1.1 Section 7.1, Section 7.3

---

#### EVENT: RECHARGE_CONFIRMED

1. **Event name:** `RECHARGE_CONFIRMED`
2. **Authoritative emitter:** RECHARGE_VALIDATOR
3. **Event class:** FACT
4. **Source OS:** Connection Lifecycle OS v1.2
5. **Consumers:** CLS (triggers PAUSED to ACTIVE)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.RECHARGE_CONFIRMED.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `connection_id` | UUID | Yes | Connection being reactivated | CL OS v1.1 Section 7.3 |
| `customer_id` | UUID | Yes | Customer who recharged | CL OS v1.1 Section 2.2 |
| `recharge_period_start` | ISO-8601 UTC | Yes | Start of new recharge period | CL OS v1.1 Section 7.3 |
| `recharge_period_end` | ISO-8601 UTC | Yes | End of new recharge period | CL OS v1.1 Section 7.3 |
| `confirmed_at` | ISO-8601 UTC | Yes | Timestamp of recharge confirmation | CL OS v1.1 Section 7.3 |
| `detection_source` | String | Yes | "CSP" or "TELEMETRY" per BDN-CL-01 | BDN-CL-01 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** If already ACTIVE -- discard. If not PAUSED -- reject. recharge_period_end <= recharge_period_start -> reject.
13. **Replay notes:** FACT. Reconstruct ACTIVE state from PAUSED. Idempotency key: event_id + connection_id. Precedence rule (CL OS v1.1 Section 7.5): if RECHARGE_CONFIRMED and PAUSE_DURATION_EXCEEDED share identical timestamps, RECHARGE_CONFIRMED takes precedence.
14. **Version notes:** event_version = 1.
15. **Source references:** CL OS v1.1 Section 7.1, Section 7.3, Section 7.5

---

### 3.7 Compensation OS (CS)

**Source OS:** Compensation OS v1.6
**Authoritative emitter:** CS (Compensation Service)
**Events:** 5 (5 Facts)

---

#### EVENT: COMP_ENTITLEMENT_UPDATED

1. **Event name:** `COMP_ENTITLEMENT_UPDATED`
2. **Event class:** FACT
3. **Authoritative emitter:** CS
4. **Entity scope:** csp
5. **Consumers:** projection layer (non-required) (CSP_EARNINGS_VIEW)
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.COMP_ENTITLEMENT_UPDATED.v1`
7. **When emitted:** Whenever Compensation OS produces or revises the authoritative earnings outcome for a CSP for a specific earning period.

8. **Payload:**

| Field | Type | Required | Source |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose entitlement changed |
| `earning_period_id` | String | Yes | Period identifier (e.g. `2026-02`) |
| `earning_period_start` | ISO-8601 UTC | Yes | Start of earning period |
| `earning_period_end` | ISO-8601 UTC | Yes | End of earning period |
| `base_payout_amount` | Decimal (INR) | Yes | Authoritative earned base payout |
| `bonus_tier` | Enum: NONE / GOOD / VERY_GOOD / EXCELLENT | Yes | Current bonus tier outcome |
| `upside_status` | Enum: ACTIVE / PAUSED / INELIGIBLE / EARNED | Yes | Current upside outcome state |
| `entitlement_status` | Enum: PROVISIONAL / FINAL | Yes | PROVISIONAL = in-period live view; FINAL = window-close computation |
| `computed_at` | ISO-8601 UTC | Yes | When CS computed this entitlement |
| `reason_code` | String | No | Machine-readable reason if status changed materially |
| `rate_card_version` | String | Yes | Active rate card version at computation |

9. **Required fields:** csp_id, earning_period_id, earning_period_start, earning_period_end, base_payout_amount, bonus_tier, upside_status, entitlement_status, computed_at, rate_card_version
10. **Optional fields:** reason_code
11. **Validation failures:** earning_period_end <= earning_period_start -> reject. base_payout_amount < 0 -> reject. entitlement_status not in {PROVISIONAL, FINAL} -> reject.
12. **Suppression (Visibility OS v1.1):** base_payout_amount computation formula, rate card logic SUPPRESSED for R1. R1 sees: earning_period_id, bonus_tier, upside_status, entitlement_status only.
13. **Replay notes:** FACT. Reconstructs compensation entitlement state per csp_id per earning_period_id. Latest event per pair is authoritative.
14. **Version notes:** event_version = 1.
15. **Source references:** Compensation OS v1.6 Section 8.2, RMS Spec v1.0 CSP_EARNINGS_VIEW

---

#### EVENT: COMP_SETTLEMENT_STATUS_UPDATED

1. **Event name:** `COMP_SETTLEMENT_STATUS_UPDATED`
2. **Event class:** FACT
3. **Authoritative emitter:** CS
4. **Entity scope:** csp
5. **Consumers:** projection layer (non-required) (CSP_EARNINGS_VIEW)
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.COMP_SETTLEMENT_STATUS_UPDATED.v1`

8. **Payload:**

| Field | Type | Required | Source |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose settlement state changed |
| `earning_period_id` | String | Yes | Links to COMP_ENTITLEMENT_UPDATED |
| `settlement_status` | Enum: PENDING / IN_PROGRESS / SETTLED / FROZEN / FAILED | Yes | Current settlement state |
| `settlement_reference_id` | String | No | Payment obligation reference if available |
| `status_changed_at` | ISO-8601 UTC | Yes | Timestamp of state change |
| `failure_reason_code` | String | No | Present only when settlement_status = FAILED |

9. **Required fields:** csp_id, earning_period_id, settlement_status, status_changed_at
10. **Optional fields:** settlement_reference_id, failure_reason_code
11. **Validation failures:** failure_reason_code present when settlement_status != FAILED -> reject. earning_period_id absent -> reject.
12. **Replay notes:** FACT. Reconstructs settlement state per (csp_id, earning_period_id). Latest event per pair is authoritative.
13. **Version notes:** event_version = 1.
14. **Source references:** Compensation OS v1.6 Section 8.2, RMS Spec v1.0 CSP_EARNINGS_VIEW

---

#### EVENT: COMP_CONNECTION_CREDIT_ISSUED

1. **Event name:** `COMP_CONNECTION_CREDIT_ISSUED`
2. **Authoritative emitter:** Compensation Service (CS)
3. **Event class:** FACT
4. **Source OS:** Compensation OS v1.7
5. **Consumers:** projection layer (non-required) (CSP_EARNINGS_VIEW -- per-credit ledger entries for R1 wallet display)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.COMP_CONNECTION_CREDIT_ISSUED.v1`

8. **Base envelope:** Standard (Section 1) -- entity_scope = csp, entity_id = csp_id

9. **Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP receiving the credit |
| `credit_type` | Enum: CONNECTION_ENTITLEMENT / BONUS_CREDIT / PROGRAM_CREDIT / CAPABILITY_RESET_SUPPORT | Yes | Type of credit being issued |
| `amount` | Integer (paise) | Yes | Credit amount in paise. Must be > 0. |
| `connection_id` | UUID | Conditional | Required when credit_type = CONNECTION_ENTITLEMENT. Absent for all other types. |
| `recharge_event_ref` | String | Conditional | Required when credit_type = CONNECTION_ENTITLEMENT. References the RECHARGE_CONFIRMED event that triggered this credit. |
| `program_ref` | String | Conditional | Required when credit_type = BONUS_CREDIT or PROGRAM_CREDIT. References the program or bonus rule applied. |
| `earning_period_id` | String | Yes | Settlement cycle this credit belongs to. |
| `credit_sequence` | Integer | Yes | Globally monotonically increasing per csp_id. Enables unambiguous cross-period ledger reconstruction. |
| `issued_at` | ISO-8601 UTC | Yes | Timestamp of credit issuance. |

10. **Required fields:** csp_id, credit_type, amount, earning_period_id, credit_sequence, issued_at
11. **Conditional fields:** connection_id + recharge_event_ref (required if credit_type = CONNECTION_ENTITLEMENT); program_ref (required if credit_type = BONUS_CREDIT or PROGRAM_CREDIT)
12. **Validation failures:** amount <= 0 -> reject. connection_id absent when credit_type = CONNECTION_ENTITLEMENT -> reject. connection_id present when credit_type != CONNECTION_ENTITLEMENT -> reject. program_ref absent when credit_type = BONUS_CREDIT or PROGRAM_CREDIT -> reject. credit_sequence not globally monotonically increasing per csp_id -> reject.
13. **Replay notes:** FACT. Reconstruct CS earnings credit ledger per csp_id ordered globally by credit_sequence. Idempotency: recharge_event_ref is the deduplication key for CONNECTION_ENTITLEMENT credits (INV-CS-08). Forward-only per INV-CS-07.
14. **Version notes:** event_version = 1.
15. **Source references:** Compensation OS v1.7 INV-CS-07, Rate Card

---

#### EVENT: COMP_INTERVENTION_SUPPORT_CREATED

1. **Event name:** `COMP_INTERVENTION_SUPPORT_CREATED`
2. **Authoritative emitter:** CS (Compensation Service)
3. **Event class:** FACT
4. **Source:** Compensation OS v1.8 Section D
5. **Consumers:** projection layer (non-required) (CSP earnings view), PS (Payment Service -- settlement)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.COMP_INTERVENTION_SUPPORT_CREATED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `intervention_id` | UUID | Yes | CI OS intervention record this disbursement relates to |
| `csp_id` | UUID | Yes | CSP receiving support |
| `amount` | Integer (paise) | Yes | Disbursement amount. <= P103 x compliant_bonus_ceiling. |
| `type` | String (constant) | Yes | Always "INTERVENTION_SUPPORT" -- distinct from bonus and carry-fee |
| `created_at` | ISO-8601 UTC | Yes | Timestamp of disbursement record creation |

**Governance rules:**
- **Trigger:** Created only on receiving CI_SUPPORT_DISBURSEMENT_APPROVED from CIS.
- **Idempotency:** intervention_id is the idempotency key. Duplicate CI_SUPPORT_DISBURSEMENT_APPROVED must not create duplicate disbursement.
- **Bonus independence:** INTERVENTION_SUPPORT does not affect bonus eligibility or Quality OS measurement.
- **Financial cap:** amount <= P103 x compliant_bonus_ceiling AND <= P104 (Constitutional hard ceiling).

---

#### EVENT: SETTLEMENT_LOCKED

1. **Event name:** `SETTLEMENT_LOCKED`
2. **Authoritative emitter:** CS (Compensation Service)
3. **Event class:** FACT
4. **Source:** Scaffold v2.1 Appendix A Section A.3 -- Settlement finality
5. **Consumers:** PS (Payment Service -- primary), projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.SETTLEMENT_LOCKED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose settlement is locked |
| `cycle_id` | String | Yes | Canonical cycle identifier per Scaffold Section 3.1 format: `{cycle_type}:{period_start}:{period_end}` |
| `locked_amount` | Integer (paise) | Yes | Immutable settlement amount for this cycle. After emission, no recomputation. |
| `locked_at` | ISO-8601 UTC | Yes | Timestamp of finality |
| `entitlement_breakdown` | Object | Yes | Components: `{ connection_credit, excellence_bonus, intervention_support, carry_fee_debit, net_amount }` |
| `enforcement_posture_at_lock` | String | Yes | Enforcement posture snapshot used for this cycle's calculation |

**Governance rules:**
- **Finality:** After SETTLEMENT_LOCKED, the locked_amount is immutable. No event may cause recomputation for this cycleId.
- **Late arrivals:** Events arriving after SETTLEMENT_LOCKED for the same cycleId are forward-only -- applied to next cycle.
- **Payment dependency:** Payment Service must not execute settlement until SETTLEMENT_LOCKED is received.

**Replay notes:** FACT. Reconstruct settlement finality state. locked_amount is the authoritative economic truth for the cycle.

---

#### EVENT: COMP_POSTURE_CHANGED

1. **Event name:** `COMP_POSTURE_CHANGED`
2. **Authoritative emitter:** CS (Compensation Service)
3. **Event class:** FACT
4. **Entity scope:** csp
5. **Consumers:** PS (req), projection layer (non-required)
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.COMP_POSTURE_CHANGED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose compensation posture changed |
| `previous_posture` | Enum: FULL / BONUS_SUSPENDED / FINANCIAL_HOLD / PAYOUT_FROZEN | Yes | Posture before change. Per Compensation OS v1.9 §3.1 posture states. |
| `new_posture` | Enum: FULL / BONUS_SUSPENDED / FINANCIAL_HOLD / PAYOUT_FROZEN | Yes | Posture after change. Precedence: PAYOUT_FROZEN > FINANCIAL_HOLD > BONUS_SUSPENDED > FULL. |
| `posture_reason` | String | Yes | Machine-readable reason for posture change |
| `effective_at` | ISO-8601 UTC | Yes | Timestamp when new posture takes effect |

---

#### EVENT: SETTLEMENT_CORRECTION_ISSUED

1. **Event name:** `SETTLEMENT_CORRECTION_ISSUED`
2. **Authoritative emitter:** CS (Compensation Service)
3. **Event class:** FACT
4. **Entity scope:** csp
5. **Consumers:** PS (req), projection layer (non-required)
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.SETTLEMENT_CORRECTION_ISSUED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `correction_event_id` | UUID | Yes | Unique identity for this correction. Primary key and idempotency anchor. |
| `csp_id` | UUID | Yes | CSP receiving correction |
| `original_settlement_ref` | UUID | Yes | Reference to the original SETTLEMENT_LOCKED event |
| `correction_amount` | Integer (paise) | Yes | Correction amount (positive = credit to CSP, negative = debit) |
| `correction_intent` | Enum: PAYABLE / RECOVERY_REQUIRED | Yes | CS economic intent. PAYABLE = CSP owed money. RECOVERY_REQUIRED = money must be recovered. PS resolves execution outcome. |
| `correction_source` | String | Yes | System that identified the error |
| `correction_reason_code` | Enum | Yes | Machine-readable correction reason |
| `approval_reference` | String | Yes | Reference to the approval that authorized this correction |
| `corrected_at` | ISO-8601 UTC | Yes | When correction was computed. Metadata only — NOT part of identity or dedup logic. |

---

### 3.8 Enforcement OS (ES)

**Source OS:** Enforcement & FPV OS v1.5+
**Authoritative emitter:** ES (Enforcement Service)
**Events:** 4 (4 Facts)

---

#### EVENT: ENFORCEMENT_POSTURE_UPDATED

1. **Event name:** `ENFORCEMENT_POSTURE_UPDATED`
2. **Event class:** FACT
3. **Authoritative emitter:** ES
4. **Entity scope:** csp
5. **Consumers:** CS (required), DAS (required), projection layer (non-required) (CSP_ENFORCEMENT_VIEW)
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.ENFORCEMENT_POSTURE_UPDATED.v1`
7. **When emitted:** Whenever the authoritative outward enforcement posture changes for a CSP. One event per posture change.

8. **Payload:**

| Field | Type | Required | Source |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose posture changed |
| `posture_state` | Enum: ACTIVE / RESTRICTED / SUSPENDED / TERMINATED | Yes | Current authoritative posture -- precedence-resolved |
| `dominant_track` | Enum: PERFORMANCE / INTEGRITY | Yes | Internal track driving current outward posture |
| `reason_code` | String | Yes | Machine-readable reason |
| `posture_changed_at` | ISO-8601 UTC | Yes | When posture changed |
| `prior_posture_state` | Enum: ACTIVE / RESTRICTED / SUSPENDED / TERMINATED | No | Previous posture -- useful for diffing and audit |

9. **Required fields:** csp_id, posture_state, dominant_track, reason_code, posture_changed_at
10. **Optional fields:** prior_posture_state
11. **Validation failures:** posture_state not in enum -> reject. dominant_track not in enum -> reject. reason_code absent -> reject.
12. **Suppression (Visibility OS v1.1):** Enforcement threshold values SUPPRESSED for R1. R1 sees: posture_state, reason_code, posture_changed_at only.
13. **Replay notes:** FACT. Reconstructs enforcement posture per csp_id. Latest event per csp_id is authoritative.
14. **Version notes:** event_version = 1.
15. **Source references:** Enforcement OS v1.5 Section 8.2, RMS Spec v1.0 CSP_ENFORCEMENT_VIEW

---

#### EVENT: CAPABILITY_RESET_TRIGGERED

1. **Event name:** `CAPABILITY_RESET_TRIGGERED`
2. **Authoritative emitter:** ES (Enforcement Service)
3. **Event class:** FACT
4. **Source OS:** Enforcement OS v1.5 (amended) / CI OS v1.0 Section 7.1
5. **Consumers:** CIS (primary -- starts CI OS lifecycle)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.CAPABILITY_RESET_TRIGGERED.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `csp_id` | UUID | Yes | CSP for whom capability reset is triggered | CI OS v1.0 Section 7.1 |
| `trigger_reason` | Enum: INSTALLATION_DEFECT_PATTERN / SERVICE_RESOLUTION_PATTERN / INFRASTRUCTURE_FAILURE_PATTERN / MULTIPLE_DOMAIN_FAILURE / AT_RISK_PERSISTENT | Yes | Domain-specific reason for trigger | CI OS v1.0 Section 7.3 |
| `trigger_source_state` | Enum: AT_RISK_PERSISTENT / NON_COMPLIANT | Yes | Quality OS state that caused trigger | CI OS v1.0 Section 2.2 |
| `is_relapse` | Boolean | Yes | True if trigger within P108 cycles of prior RECOVERY_CONFIRMED | CI OS v1.0 Section 7.5 |
| `evaluation_window` | Integer | Yes | Number of Quality OS cycles evaluated before trigger | Enforcement OS |
| `effective_at` | ISO-8601 UTC | Yes | Timestamp of trigger emission | |

10. **Required fields:** All required.
11. **Validation failures:** trigger_reason not in enum -> reject. trigger_source_state not in enum -> reject.
12. **Replay notes:** FACT. Reconstruct enforcement trigger state. is_relapse flag preserves relapse history.
13. **Version notes:** event_version = 1.
14. **Source references:** CI OS v1.0 Section 2.2, Section 7.1

---

#### EVENT: RESET_CLEARED

1. **Event name:** `RESET_CLEARED`
2. **Authoritative emitter:** ES (Enforcement Service)
3. **Event class:** FACT
4. **Source:** ISS-ENF-03 (Pristine Audit) + Enforcement OS v1.6 amendment
5. **Consumers:** projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.RESET_CLEARED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose enforcement reset was cleared |
| `intervention_id` | UUID | Yes | Reference to the CI intervention that triggered recovery |
| `previous_posture` | Enum: RESTRICTED | Yes | Enforcement posture before clearing (always RESTRICTED) |
| `new_posture` | Enum: ACTIVE | Yes | Enforcement posture after clearing (always ACTIVE) |
| `cleared_at` | ISO-8601 UTC | Yes | Timestamp when the reset was cleared |

**Governance:** Emitted by ES on consuming CI_RECOVERY_CONFIRMED. ES domain Fact -- CIS does not emit RESET_CLEARED directly.

---

#### EVENT: ES_HEALTHY_CYCLE_CONFIRMED

1. **Event name:** `ES_HEALTHY_CYCLE_CONFIRMED`
2. **Authoritative emitter:** ES
3. **Event class:** FACT
4. **Source:** BDN-ENF-02
5. **Consumers:** CS (health gate on posture-dependent economics), projection layer (non-required)
6. **Entity scope:** system
7. **Partition key:** event_id

**Glue Schema ID:** `wiom.ES_HEALTHY_CYCLE_CONFIRMED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `cycle_id` | UUID | Yes | Unique identifier of the evaluation cycle |
| `evaluation_window_start` | ISO-8601 UTC | Yes | Start of the evaluation window |
| `evaluation_window_end` | ISO-8601 UTC | Yes | End of the evaluation window |
| `posture_computations_completed` | Integer | Yes | Number of posture computations completed in this cycle |
| `confirmed_at` | ISO-8601 UTC | Yes | Timestamp when the healthy cycle was confirmed |

**Governance:** CS checks for this event per eval cycle. Missing -> POSTURE_UNVERIFIED settlement.

---

### 3.9 Asset Custody OS (ACS)

**Service:** Asset Custody Service (ACS)
**OS:** Asset Custody Lifecycle OS v1.3+ (v1.4 for ordering events)
**Entity scope:** asset (netbox_id) for device-scoped events; csp (csp_id) for CSP-aggregate events
**Events:** 12 (12 Facts)

---

#### EVENT: CUSTODY_STATE_CHANGED

1. **Event name:** `CUSTODY_STATE_CHANGED`
2. **Authoritative emitter:** ACS
3. **Event class:** FACT
4. **Source OS:** Asset Custody Lifecycle OS v1.3
5. **Consumers:** PS (req), projection layer (non-required) (CSP_CONNECTION_VIEW -- device status fields)
6. **Entity scope:** asset
7. **Partition key:** netbox_id

**Glue Schema ID:** `wiom.CUSTODY_STATE_CHANGED.v1`

8. **Base envelope:** Standard (Section 1) -- entity_scope = asset, entity_id = netbox_id

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `netbox_id` | UUID | Yes | NetBox device identifier | ACS OS v1.3 ASM-ACO-01 |
| `csp_id` | UUID | Yes | Current custodian CSP | ACS OS v1.3 Section 2.1 item 2 |
| `previous_state` | Enum: CUSTODIED / DEPLOYED / IDLE / RETRIEVAL_PENDING / RETURNED / DAMAGED / LOST / WRITTEN_OFF / REASSIGNED | Yes | State before transition. OI-ACS-03: OS uses CUSTODIED not ASSIGNED — aligned to ACS OS v1.5 §4.2. | ACS OS v1.5 Section 4.2 |
| `new_state` | Enum: CUSTODIED / DEPLOYED / IDLE / RETRIEVAL_PENDING / RETURNED / DAMAGED / LOST / WRITTEN_OFF / REASSIGNED | Yes | State after transition. OI-ACS-03: OS uses CUSTODIED not ASSIGNED — aligned to ACS OS v1.5 §4.2. | ACS OS v1.5 Section 4.2 |
| `transition_reason` | Enum: INSTALLATION_CONFIRMED / CUSTOMER_DEACTIVATED / RETRIEVAL_INITIATED / HANDOVER_CONFIRMED / LOSS_DECLARED / RETRIEVAL_TIMEOUT / DAMAGE_CONFIRMED / WRITEOFF_CONFIRMED / REASSIGNMENT_RECORDED | Yes | Machine-readable trigger | ACS OS v1.3 Section 4.2 |
| `idle_days` | Integer | Conditional | Required when new_state = CUSTODIED or IDLE. Absent for DEPLOYED and terminal states. | ACS OS v1.5 Section 4.3, P19 |
| `transitioned_at` | ISO-8601 UTC | Yes | Timestamp of state transition | ACS OS v1.3 Section 2.1 item 10 |

10. **Required fields:** netbox_id, csp_id, previous_state, new_state, transition_reason, transitioned_at
11. **Optional fields:** idle_days (required when new_state = CUSTODIED or IDLE)
12. **Validation failures:** previous_state = new_state -> reject. Invalid state enum -> reject. idle_days absent when new_state = CUSTODIED or IDLE -> reject.
13. **Replay notes:** FACT. Reconstruct NetBox custody state from ordered replay per netbox_id. Forward-only per INV-ACO-02.
14. **Version notes:** event_version = 1.
15. **Source references:** ACS OS v1.3 Section 4.1, Section 4.2, Section 4.3, ASM-ACO-01, INV-ACO-02

---

#### EVENT: CUSTODY_CARRY_FEE_ACCRUED

1. **Event name:** `CUSTODY_CARRY_FEE_ACCRUED`
2. **Authoritative emitter:** ACS
3. **Event class:** FACT
4. **Source OS:** Asset Custody Lifecycle OS v1.3
5. **Consumers:** CS (required), PS (required), projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.CUSTODY_CARRY_FEE_ACCRUED.v1`

8. **Base envelope:** Standard (Section 1) -- entity_scope = csp, entity_id = csp_id

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose idle devices accrued carry-fee units | ACS OS v1.3 Section 5.1 |
| `total_accrual_units` | Integer | Yes | Total idle-device-days accrued. Units only -- no currency per INV-ACO-03. | ACS OS v1.3 Section 5.1 |
| `idle_device_count` | Integer | Yes | Count of devices in CUSTODIED or IDLE state | ACS OS v1.5 Section 5.1 |
| `cycle_start` | ISO-8601 UTC | Yes | Start of settlement cycle | ACS OS v1.3 Section 5.1 |
| `cycle_end` | ISO-8601 UTC | Yes | End of settlement cycle | ACS OS v1.3 Section 5.1 |
| `drill_down_ref` | String | Yes | Reference ID for per-device breakdown | ACS OS v1.3 Section 5.1 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** total_accrual_units < 0 -> reject. cycle_end <= cycle_start -> reject. idle_device_count < 0 -> reject.
13. **Replay notes:** FACT. Reconstruct accrual history per csp_id per cycle. INV-ACO-03: zero monetary constants. INV-ACO-09: every cycle must account for every idle NetBox.
14. **Version notes:** event_version = 1.
15. **Source references:** ACS OS v1.3 Section 5.1, INV-ACO-03, INV-ACO-09

---

#### EVENT: CUSTODY_CONDITION_CLASSIFIED

1. **Event name:** `CUSTODY_CONDITION_CLASSIFIED`
2. **Authoritative emitter:** ACS
3. **Event class:** FACT
4. **Source OS:** Asset Custody Lifecycle OS v1.3
5. **Consumers:** PS (req -- deposit eligibility input)
6. **Entity scope:** asset
7. **Partition key:** netbox_id

**Glue Schema ID:** `wiom.CUSTODY_CONDITION_CLASSIFIED.v1`

8. **Base envelope:** Standard (Section 1) -- entity_scope = asset, entity_id = netbox_id

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `netbox_id` | UUID | Yes | NetBox being classified | ACS OS v1.3 Section 5.4 |
| `csp_id` | UUID | Yes | CSP who held custody | ACS OS v1.3 Section 5.4 |
| `condition_classification` | Enum: FUNCTIONAL / DAMAGED / LOST | Yes | Field inspection classification only -- no inference (INV-ACO-07) | ACS OS v1.3 Section 5.4 |
| `condition_detail` | String | Yes | Free-text condition detail | ACS OS v1.3 Section 5.4 |
| `classified_at` | ISO-8601 UTC | Yes | Timestamp of classification | ACS OS v1.3 Section 5.4 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** condition_classification not in enum -> reject. condition_detail absent -> reject (INV-ACO-10).
13. **Replay notes:** FACT. No currency, no claim factor -- Rate Card maps, Payment OS executes.
14. **Version notes:** event_version = 1. Binary classification for v1 per TRD-ACO-03.
15. **Source references:** ACS OS v1.3 Section 5.4, INV-ACO-07, INV-ACO-10, TRD-ACO-03

---

#### EVENT: CUSTODY_CONFIRMED

1. **Event name:** `CUSTODY_CONFIRMED`
2. **Authoritative emitter:** ACS
3. **Event class:** FACT
4. **Source OS:** Asset Custody Lifecycle OS v1.3
5. **Consumers:** PS (required), projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.CUSTODY_CONFIRMED.v1`

8. **Base envelope:** Standard (Section 1) -- entity_scope = csp, entity_id = csp_id

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose custody is fully resolved | ACS OS v1.3 Section 2.1 item 7 |
| `total_devices_resolved` | Integer | Yes | Count of NetBoxes in terminal state | ACS OS v1.3 INV-ACO-11 |
| `resolution_summary` | Object | Yes | `{returned: N, damaged: N, lost: N, written_off: N}` | ACS OS v1.3 Section 2.1 item 7 |
| `confirmed_at` | ISO-8601 UTC | Yes | Timestamp when all devices terminal | ACS OS v1.3 INV-ACO-11 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** total_devices_resolved < 1 -> reject. resolution_summary must sum to total_devices_resolved. INV-ACO-11: fires ONLY when ALL devices terminal.
13. **Replay notes:** FACT. Binding input for Payment OS Tranche 2 per ACS OS Section 6.5. Runtime Architecture EC-05: PS must wait for this Fact.
14. **Version notes:** event_version = 1.
15. **Source references:** ACS OS v1.3 Section 2.1 item 7, Section 6.5, INV-ACO-11, Runtime Architecture EC-05

---

#### EVENT: CUSTODY_PATTERN_UPDATED

1. **Event name:** `CUSTODY_PATTERN_UPDATED`
2. **Authoritative emitter:** ACS
3. **Event class:** FACT
4. **Source OS:** Asset Custody Lifecycle OS v1.3
5. **Consumers:** ES (req — custody pattern input for posture evaluation), projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.CUSTODY_PATTERN_UPDATED.v1`

8. **Base envelope:** Standard (Section 1) -- entity_scope = csp, entity_id = csp_id

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose custody pattern changed | ACS OS v1.3 Section 5.3 |
| `pattern_state` | Enum: BREACH / CLEAR | Yes | BREACH = threshold crossed; CLEAR = corrected | ACS OS v1.3 Section 5.3, INV-ACO-06/06a |
| `failure_count` | Integer | Yes | Count of custody failures in window | ACS OS v1.3 Section 5.3 |
| `pattern_types` | Array of String | Yes | Types of custody failures detected | ACS OS v1.3 Section 5.3 |
| `window_ref` | String | Yes | Rolling window reference (P22) | ACS OS v1.3 Section 5.3 |
| `threshold_ref` | String | Yes | Parameter reference for threshold (P21) | ACS OS v1.3 Section 5.3, INV-ACO-06 |
| `assessed_at` | ISO-8601 UTC | Yes | Timestamp of pattern assessment | ACS OS v1.3 Section 5.3 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** pattern_state not in {BREACH, CLEAR} -> reject. failure_count < 0 -> reject. pattern_types empty on BREACH -> reject.
13. **Replay notes:** FACT. One event per state change. INV-ACO-04: ES evaluates consequence -- ACS does not apply governance.
14. **Version notes:** event_version = 1. BREACH/CLEAR collapsed per minimum surface principle.
15. **Source references:** ACS OS v1.3 Section 5.3, INV-ACO-04, INV-ACO-06, INV-ACO-06a

---

#### EVENT: DEVICE_ORDER_REQUESTED

1. **Event name:** `DEVICE_ORDER_REQUESTED`
2. **Authoritative emitter:** ACS
3. **Event class:** FACT
4. **Source:** Asset Custody OS v1.4 Section F
5. **Consumers:** projection layer (non-required) (ops dashboard)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.DEVICE_ORDER_REQUESTED.v1`

| Field | Type | Required | Description |
|---|---|---|---|
| `request_id` | UUID | Yes | Ordering record identifier |
| `csp_id` | UUID | Yes | CSP requesting device |
| `quantity_requested` | Integer | Yes | Number of devices requested |
| `requested_at` | ISO-8601 UTC | Yes | |

**Governance:** INV-ACO-13 -- at most one active ordering record per csp_id.

---

#### EVENT: DEVICE_ORDER_APPROVED

1. **Event name:** `DEVICE_ORDER_APPROVED`
2. **Authoritative emitter:** ACS
3. **Event class:** FACT
4. **Source:** Asset Custody OS v1.4 Section F
5. **Consumers:** projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.DEVICE_ORDER_APPROVED.v1`

| Field | Type | Required | Description |
|---|---|---|---|
| `request_id` | UUID | Yes | |
| `csp_id` | UUID | Yes | |
| `quantity_approved` | Integer | Yes | Devices approved |
| `cap_at_approval` | Integer | Yes | Capacity OS cap (P60) at time of approval |
| `current_device_count` | Integer | Yes | CSP's current device count |
| `approved_at` | ISO-8601 UTC | Yes | |

**Governance:** INV-ACO-14 -- Capacity OS cap (P60) evaluated at transition.

---

#### EVENT: DEVICE_ORDER_REJECTED

1. **Event name:** `DEVICE_ORDER_REJECTED`
2. **Authoritative emitter:** ACS
3. **Event class:** FACT
4. **Consumers:** projection layer (non-required)
5. **Entity scope:** csp
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.DEVICE_ORDER_REJECTED.v1`

| Field | Type | Required | Description |
|---|---|---|---|
| `request_id` | UUID | Yes | |
| `csp_id` | UUID | Yes | |
| `rejection_reason` | Enum: CAP_EXCEEDED / ELIGIBILITY_FAILED / DUPLICATE_REQUEST | Yes | |
| `rejected_at` | ISO-8601 UTC | Yes | |

**Terminal state.** No further transitions for this request_id.

---

#### EVENT: DEVICE_ORDER_DISPATCHED

1. **Event name:** `DEVICE_ORDER_DISPATCHED`
2. **Authoritative emitter:** ACS
3. **Event class:** FACT
4. **Consumers:** projection layer (non-required)
5. **Entity scope:** csp
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.DEVICE_ORDER_DISPATCHED.v1`

| Field | Type | Required | Description |
|---|---|---|---|
| `request_id` | UUID | Yes | |
| `csp_id` | UUID | Yes | |
| `dispatch_ref` | String | Yes | Logistics reference for dispatch tracking |
| `dispatched_at` | ISO-8601 UTC | Yes | |

**Next:** CSP confirms receipt -> CUSTODIED (existing v1.3 entry point).

---

#### EVENT: DEVICE_ORDER_TIMEOUT

1. **Event name:** `DEVICE_ORDER_TIMEOUT`
2. **Authoritative emitter:** ACS
3. **Event class:** FACT
4. **Consumers:** projection layer (non-required)
5. **Entity scope:** csp
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.DEVICE_ORDER_TIMEOUT.v1`

| Field | Type | Required | Description |
|---|---|---|---|
| `request_id` | UUID | Yes | |
| `csp_id` | UUID | Yes | |
| `expired_at` | ISO-8601 UTC | Yes | |
| `dispatch_confirmation_window` | Integer (hours) | Yes | P110 value at time of timeout |

**Terminal state.** Capacity cap released. CSP may submit new request.

---

#### EVENT: DEVICE_WRITE_OFF_TRIGGERED

1. **Event name:** `DEVICE_WRITE_OFF_TRIGGERED`
2. **Authoritative emitter:** ACS
3. **Event class:** FACT
4. **Source:** BDN-ACS-01

**Glue Schema ID:** `wiom.DEVICE_WRITE_OFF_TRIGGERED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `netbox_id` | UUID | Yes | Device whose write-off was triggered |
| `csp_id` | UUID | Yes | CSP in custody of the device |
| `return_initiated_at` | ISO-8601 UTC | Yes | Timestamp when device return was originally initiated |
| `write_off_window` | String | Yes | P159 value — window after which non-return triggers write-off |
| `triggered_at` | ISO-8601 UTC | Yes | Timestamp when write-off was triggered |

---

#### EVENT: DEVICE_WRITE_OFF_CONFIRMED

1. **Event name:** `DEVICE_WRITE_OFF_CONFIRMED`
2. **Authoritative emitter:** ACS
3. **Event class:** FACT
4. **Source:** BDN-ACS-01
5. **Consumers:** XS (custody gate satisfied), PS (liability settlement), ES (pattern signal), projection layer (non-required)

**Glue Schema ID:** `wiom.DEVICE_WRITE_OFF_CONFIRMED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `netbox_id` | UUID | Yes | Device that was written off |
| `csp_id` | UUID | Yes | CSP in custody of the device |
| `accrued_carry_fee` | Integer (units) | Yes | Total carry fee accrued before write-off. OS INV-ACO-03 authority — units not paise. PS converts to paise at consumption time using Rate Card. |
| `carry_fee_cap` | Integer (units) | Yes | P160 value — maximum carry fee cap applied. OS INV-ACO-03 authority — units not paise. PS converts to paise at consumption time using Rate Card. |
| `device_value` | Integer (units) | Yes | P161 value — device value used for liability calculation. OS INV-ACO-03 authority — units not paise. PS converts to paise at consumption time using Rate Card. |
| `total_liability` | Integer (units) | Yes | Total liability amount (carry fee + device value). OS INV-ACO-03 authority — units not paise. PS converts to paise at consumption time using Rate Card. |
| `deposit_forfeited` | Integer (units) | Yes | Deposit amount forfeited against liability. OS INV-ACO-03 authority — units not paise. PS converts to paise at consumption time using Rate Card. |
| `residual` | Integer (units) | Yes | Residual amount due after deposit forfeiture. OS INV-ACO-03 authority — units not paise. PS converts to paise at consumption time using Rate Card. |
| `satisfies_custody_gate` | Boolean | Yes | ACS's verdict: Tranche 2 custody gate is satisfied as of this event. ACS determines; boolean is its verdict |
| `confirmed_at` | ISO-8601 UTC | Yes | Timestamp when write-off was confirmed |

**Governance:** Terminal. Carry fee stops. Exit S5 custody gate satisfied.

---

#### EVENT: ASSET_LIABILITY_SETTLED

1. **Event name:** `ASSET_LIABILITY_SETTLED`
2. **Authoritative emitter:** PS (Payment Service)
3. **Event class:** FACT
4. **Source:** BDN-ACS-01

**Glue Schema ID:** `wiom.ASSET_LIABILITY_SETTLED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `netbox_id` | UUID | Yes | Device whose liability was settled |
| `csp_id` | UUID | Yes | CSP whose asset liability was settled |
| `settlement_type` | Enum: WRITE_OFF | Yes | Type of settlement (WRITE_OFF for non-returned devices) |
| `deposit_applied` | Integer (paise) | Yes | Deposit amount applied toward settlement |
| `residual_due` | Integer (paise) | Yes | Residual amount still due after deposit application |
| `settled_at` | ISO-8601 UTC | Yes | Timestamp when liability was settled |

---

### 3.10 Payment & Settlement OS (PS)

**Authoritative emitter:** PS (Payment Service)
**Events:** 6 (5 Facts, 1 Internal)

---

#### EVENT: DEPOSIT_BALANCE_UPDATED

1. **Event name:** `DEPOSIT_BALANCE_UPDATED`
2. **Authoritative emitter:** Payment Service (PS)
3. **Event class:** FACT
4. **Source OS:** Payment OS v1.5
5. **Consumers:** projection layer (non-required) (CSP_EARNINGS_VIEW deposit ledger display for R1)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.DEPOSIT_BALANCE_UPDATED.v1`

8. **Base envelope:** Standard (Section 1) -- entity_scope = csp, entity_id = csp_id

9. **Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose deposit ledger is updated |
| `entry_type` | Enum: INITIAL_DEPOSIT / DEVICE_ISSUED / DEVICE_RETURN_CREDIT / DAMAGE_CLAIM / LOSS_RECOVERY / SETTLEMENT_RELEASE / SECURITY_PAID / SECURITY_FROM_WALLET | Yes | Type of ledger entry |
| `amount` | Integer (paise) | Yes | Amount in paise. Always positive -- direction by entry_type. |
| `netbox_id` | UUID | Conditional | Required for DEVICE_ISSUED, DEVICE_RETURN_CREDIT, DAMAGE_CLAIM, LOSS_RECOVERY. |
| `condition_ref` | String | Conditional | Required for DAMAGE_CLAIM and LOSS_RECOVERY. References CUSTODY_CONDITION_CLASSIFIED. |
| `current_ledger_balance` | Integer (paise) | Yes | Running deposit pool balance after this entry. |
| `credited_balance` | Integer (paise) | Yes | Total DEVICE_RETURN_CREDIT entries accrued -- locked until F&F. |
| `claimed_balance` | Integer (paise) | Yes | Total DAMAGE_CLAIM + LOSS_RECOVERY entries. |
| `cash_status` | Enum: PENDING_SETTLEMENT / SETTLED | Yes | PENDING_SETTLEMENT when credit will be paid in next cycle. SETTLED when payout executed. |
| `devices_issued` | Integer | Yes | Total devices currently issued (cumulative). |
| `devices_returned` | Integer | Yes | Total devices returned in good condition (cumulative). |
| `devices_pending` | Integer | Yes | Devices not yet returned. |
| `entry_sequence` | Integer | Yes | Monotonically increasing per csp_id. Enables ordered replay. |
| `correction_ref` | Integer | Conditional | Required when correcting a prior entry. References entry_sequence of original. |
| `cross_ledger_ref` | UUID | Conditional | Required when entry_type = SECURITY_FROM_WALLET. References the correlation_id linking this deposit credit to the corresponding wallet debit (NETBOX_SECURITY_DEDUCTION). Enables atomic cross-ledger audit trail. |
| `updated_at` | ISO-8601 UTC | Yes | Timestamp of ledger entry. |

10. **Required fields:** All fields above
11. **Conditional fields:** netbox_id (for device-level entries); condition_ref (for damage/loss entries); correction_ref (for corrections); cross_ledger_ref (for SECURITY_FROM_WALLET entries)
12. **Validation failures:** amount <= 0 -> reject. current_ledger_balance < 0 after debit -> reject. netbox_id absent for device entries -> reject. condition_ref absent for damage/loss -> reject. cash_status = SETTLED on non-SETTLEMENT_RELEASE -> reject. entry_sequence not monotonically increasing -> reject.
13. **Replay notes:** FACT. Reconstruct deposit ledger per csp_id ordered by entry_sequence. Forward-only per INV-PS-08. Correction entries carry correction_ref. Three-layer separation: ACS owns device state -> PS owns deposit ledger -> PS settlement cycle executes payout.
14. **Version notes:** event_version = 1.
15. **Source references:** Payment OS v1.5 INV-PS-08, INV-PS-09, INV-PS-10

---

#### EVENT: SETTLEMENT_EXECUTION_COMPLETE

1. **Event name:** `SETTLEMENT_EXECUTION_COMPLETE`
2. **Authoritative emitter:** PS (Payment Service)
3. **Event class:** FACT
4. **Entity scope:** csp
5. **Consumers:** XS (req), CS (req), projection layer (non-required)
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.SETTLEMENT_EXECUTION_COMPLETE.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose settlement was executed |
| `settlement_id` | UUID | Yes | Settlement record identifier |
| `exit_financial_status` | Enum: CLEAN/RESIDUAL_DUE/WRITTEN_OFF | Yes | Financial status at settlement completion |
| `settled_amount` | Integer (paise) | Yes | Amount settled |
| `residual_amount` | Integer (paise) | Yes | Residual amount remaining |
| `completed_at` | ISO-8601 UTC | Yes | Timestamp of settlement completion |

---

#### EVENT: LIABILITY_AUTO_ADJUSTED

1. **Event name:** `LIABILITY_AUTO_ADJUSTED`
2. **Authoritative emitter:** PS (Payment Service)
3. **Event class:** INTERNAL
4. **Entity scope:** csp
5. **Consumers:** None (audit/projection only). INTERNAL — no external routing.
6. **Partition key:** csp_id

**Glue Schema ID:** N/A — INTERNAL event, not registered in Glue Schema Registry per CEF v2.0 §7

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose liability was auto-adjusted |
| `source_credit_event_id` | UUID | Yes | Event that triggered the auto-adjustment |
| `adjusted_amount` | Integer (paise) | Yes | Amount drained from incoming credit to liability |
| `liability_before` | Integer (paise) | Yes | Liability balance before adjustment |
| `liability_after` | Integer (paise) | Yes | Liability balance after adjustment |
| `adjusted_at` | ISO-8601 UTC | Yes | Timestamp of adjustment |

---

#### EVENT: WITHDRAWAL_INITIATED

1. **Event name:** `WITHDRAWAL_INITIATED`
2. **Authoritative emitter:** Payment Service (PS)
3. **Event class:** FACT
4. **Source OS:** Payment OS v1.8
5. **Consumers:** projection layer (non-required) (CSP App withdrawal status display)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.WITHDRAWAL_INITIATED.v1`

8. **Base envelope:** Standard (Section 1) -- entity_scope = csp, entity_id = csp_id

9. **Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP who initiated the withdrawal |
| `withdrawal_id` | UUID | Yes | Unique withdrawal request identifier |
| `amount` | Integer (paise) | Yes | Withdrawal amount in paise. Always positive. |
| `wallet_balance_before` | Integer (paise) | Yes | Wallet balance before reservation |
| `available_balance_after` | Integer (paise) | Yes | Available balance after reservation |
| `initiated_at` | ISO-8601 UTC | Yes | Timestamp of withdrawal initiation |

10. **Required fields:** All fields above
11. **Conditional fields:** None
12. **Validation failures:** amount <= 0 -> reject. amount > available_balance_before -> reject. withdrawal_id not unique -> reject (idempotency).
13. **Replay notes:** FACT. Reconstruct withdrawal in INITIATED state. Amount reservation is atomic with event emission.
14. **Version notes:** event_version = 1.
15. **Source references:** Payment OS v1.8 §4.5, INV-PS-17, INV-PS-21

---

#### EVENT: WITHDRAWAL_COMPLETED

1. **Event name:** `WITHDRAWAL_COMPLETED`
2. **Authoritative emitter:** Payment Service (PS)
3. **Event class:** FACT
4. **Source OS:** Payment OS v1.8
5. **Consumers:** projection layer (non-required), Notification Service (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.WITHDRAWAL_COMPLETED.v1`

8. **Base envelope:** Standard (Section 1) -- entity_scope = csp, entity_id = csp_id

9. **Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose withdrawal completed |
| `withdrawal_id` | UUID | Yes | Withdrawal request identifier (matches WITHDRAWAL_INITIATED) |
| `amount` | Integer (paise) | Yes | Withdrawal amount settled |
| `wallet_balance_after` | Integer (paise) | Yes | Wallet balance after settlement |
| `completed_at` | ISO-8601 UTC | Yes | Timestamp of banking confirmation |

10. **Required fields:** All fields above
11. **Conditional fields:** None
12. **Validation failures:** withdrawal_id must reference an existing INITIATED withdrawal -> reject if not found. amount must match WITHDRAWAL_INITIATED amount -> reject if mismatch.
13. **Replay notes:** FACT. Terminal state. Reconstruct withdrawal as COMPLETED.
14. **Version notes:** event_version = 1.
15. **Source references:** Payment OS v1.8 §4.5, INV-PS-17, INV-PS-21

---

#### EVENT: WITHDRAWAL_FAILED

1. **Event name:** `WITHDRAWAL_FAILED`
2. **Authoritative emitter:** Payment Service (PS)
3. **Event class:** FACT
4. **Source OS:** Payment OS v1.8
5. **Consumers:** projection layer (non-required), Notification Service (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.WITHDRAWAL_FAILED.v1`

8. **Base envelope:** Standard (Section 1) -- entity_scope = csp, entity_id = csp_id

9. **Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose withdrawal failed |
| `withdrawal_id` | UUID | Yes | Withdrawal request identifier (matches WITHDRAWAL_INITIATED) |
| `amount` | Integer (paise) | Yes | Withdrawal amount that was reserved |
| `failure_reason` | Enum: BANKING_FAILURE / TIMEOUT / FREEZE_INTERVENED | Yes | Reason for failure. TIMEOUT = exceeded P192 (PA_WITHDRAWAL_TIMEOUT). |
| `wallet_balance_after` | Integer (paise) | Yes | Wallet balance after reserved amount released |
| `failed_at` | ISO-8601 UTC | Yes | Timestamp of failure |

10. **Required fields:** All fields above
11. **Conditional fields:** None
12. **Validation failures:** withdrawal_id must reference an existing INITIATED withdrawal -> reject if not found. failure_reason not in enum -> reject.
13. **Replay notes:** FACT. Terminal state. Reconstruct withdrawal as FAILED. Reserved amount released back to available balance.
14. **Version notes:** event_version = 1.
15. **Source references:** Payment OS v1.8 §4.5, INV-PS-17, INV-PS-18, INV-PS-21

---

### 3.11 Support & Resolution OS (SRS)

**Service:** Support & Resolution Service (SRS)
**OS:** Support & Resolution OS v1.2 (LOCKED)
**Entity scope:** connection (connection_id) for all SRS events
**Events:** 10 (10 Facts)

**Governing Constraints for SRS Events:**

**SRS-ESR-00 -- Entity scope and partitioning:** entity_scope = connection. complaint_id is a payload field for record identity, not an event bus routing key. Engineers must not partition by complaint_id.

**SRS-ESR-01 -- Enforcement firewall:** Enforcement OS must not subscribe directly to any SRS event. Valid path: SRS -> Quality OS (pattern detection) -> Enforcement OS. Per INV-SR-18.

**SRS-ESR-02 -- Dual clock integrity:** complaint_resolution_minutes in COMPLAINT_RESOLUTION_SIGNAL must be calculated from INTAKE to RESOLVED continuously -- never reset on escalation. Per INV-SR-16.

**SRS-ESR-03 -- REDIRECTED complaints:** Complaints transitioning to REDIRECTED do not emit COMPLAINT_RESOLUTION_SIGNAL. They emit COMPLAINT_RECEIVED and COMPLAINT_CLASSIFIED only.

**SRS-ESR-04 -- UNRESOLVABLE signal parity:** COMPLAINT_RESOLUTION_SIGNAL is emitted for both CLOSED and UNRESOLVABLE outcomes. Quality OS must receive a signal for every complaint that entered the classification pipeline.

---

#### EVENT: COMPLAINT_RECEIVED

1. **Event name:** `COMPLAINT_RECEIVED`
2. **Authoritative emitter:** SRS
3. **Event class:** FACT
4. **Source OS:** Support & Resolution OS v1.0 Section 7.2
5. **Consumers:** projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.COMPLAINT_RECEIVED.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `complaint_id` | UUID | Yes | Canonical complaint identifier | SR OS v1.0 Section 4.1 |
| `connection_id` | UUID | Yes | Connection the complaint pertains to | SR OS v1.0 Section 2.1 |
| `zone_id` | UUID | Yes | Zone of the connection | SR OS v1.0 Section 7.5 |
| `customer_id` | UUID | Conditional | Customer who submitted. Required when intake_channel is not TELEMETRY. | SR OS v1.0 Section 2.4 |
| `intake_channel` | Enum: CUSTOMER_APP / CALL_CENTER / TELEMETRY / SOCIAL / FIELD | Yes | Channel through which complaint entered | SR OS v1.0 Section 2.4 |
| `raw_input` | String | Yes | Customer-reported or system-detected problem description | SR OS v1.0 Section 7.4 Layer 1 |
| `received_at` | ISO-8601 UTC | Yes | Timestamp when complaint entered INTAKE state -- resolution clock start | SR OS v1.0 Section 4.1 |

10. **Required fields:** complaint_id, connection_id, zone_id, intake_channel, raw_input, received_at
11. **Optional fields:** customer_id (absent for TELEMETRY intake)
12. **Validation failures:** Missing complaint_id -> reject. Missing connection_id -> reject. intake_channel not in enum -> reject.
13. **Replay notes:** FACT. Replay reconstructs INTAKE state entry.
14. **Version notes:** event_version = 1.
15. **Source references:** SR OS v1.0 Section 4.1, Section 7.2, INV-SR-01

---

#### EVENT: COMPLAINT_CLASSIFIED

1. **Event name:** `COMPLAINT_CLASSIFIED`
2. **Authoritative emitter:** SRS
3. **Event class:** FACT
4. **Source OS:** Support & Resolution OS v1.0 Section 7.2
5. **Consumers:** projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.COMPLAINT_CLASSIFIED.v1`

**Enforcement OS exclusion:** Enforcement OS must NOT subscribe to this event. Per SRS-ESR-01 and INV-SR-18.

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `complaint_id` | UUID | Yes | Canonical complaint identifier | SR OS v1.0 Section 4.1 |
| `connection_id` | UUID | Yes | Connection the complaint pertains to | SR OS v1.0 Section 2.1 |
| `primary_class` | Enum: SERVICE_ISSUE / INSTALLATION_DEFECT / SYSTEM_ANOMALY / REQUEST | Yes | OS-level structural classification | SR OS v1.0 Section 7.4 Layer 2 |
| `secondary_subtype` | String | Yes | Diagnostic subtype from governed registry | SR OS v1.0 Section 7.4 Layer 3 |
| `classified_at` | ISO-8601 UTC | Yes | Timestamp of CLASSIFIED state entry | SR OS v1.0 Section 4.1 |
| `classification_latency_minutes` | Integer | Yes | Minutes from received_at to classified_at | SR OS v1.0 Section 5, P89 |
| `will_redirect` | Boolean | Yes | True if primary_class = REQUEST | SR OS v1.0 Section 4.3 |

10. **Required fields:** All fields above
11. **Optional fields:** None
12. **Validation failures:** primary_class not in enum -> reject. Missing secondary_subtype -> reject.
13. **Replay notes:** FACT. will_redirect determines next event path.
14. **Version notes:** event_version = 1.
15. **Source references:** SR OS v1.0 Section 7.4, Section 4.3, INV-SR-02, INV-SR-14

---

#### EVENT: COMPLAINT_TASK_CREATED

1. **Event name:** `COMPLAINT_TASK_CREATED`
2. **Authoritative emitter:** SRS
3. **Event class:** FACT
4. **Source OS:** Support & Resolution OS v1.0 Section 7.2
5. **Consumers:** projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.COMPLAINT_TASK_CREATED.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `complaint_id` | UUID | Yes | Canonical complaint identifier | SR OS v1.0 Section 4.1 |
| `connection_id` | UUID | Yes | Connection | SR OS v1.0 Section 2.1 |
| `zone_id` | UUID | Yes | Zone of the connection | SR OS v1.0 Section 7.5 |
| `task_id` | UUID | Yes | Canonical task identifier | SR OS v1.0 Section 4.3 |
| `task_type` | Enum: RESTORE / DIAGNOSTIC_CHECK / INSTALLATION_REVIEW | Yes | Response family assigned | SR OS v1.0 Section 7.4 Layer 2 |
| `executor_type` | Enum: CSP / PLATFORM | Yes | Executor domain | SR OS v1.0 Section 7.5 |
| `executor_id` | UUID | Yes | Identifier of assigned executor | SR OS v1.0 Section 7.5 |
| `primary_class` | Enum: SERVICE_ISSUE / INSTALLATION_DEFECT / SYSTEM_ANOMALY | Yes | Classification inherited | SR OS v1.0 Section 7.4 |
| `zone_anomaly_override` | Boolean | Yes | True if overridden to PLATFORM due to active SYSTEM_ANOMALY | SR OS v1.0 Section 7.5 |
| `assigned_at` | ISO-8601 UTC | Yes | Timestamp of ASSIGNED state entry | SR OS v1.0 Section 4.1 |
| `sla_deadline_at` | ISO-8601 UTC | Yes | Computed deadline = assigned_at + P91 or P92 | SR OS v1.0 Section 5 |

10. **Required fields:** All fields required.
11. **Validation failures:** task_type not in allowed families for primary_class -> reject. executor_type not in enum -> reject. Missing sla_deadline_at -> reject.
12. **Replay notes:** FACT. sla_deadline_at is derived -- recompute from assigned_at + SPR parameters during replay.
13. **Version notes:** event_version = 1.
14. **Source references:** SR OS v1.0 Section 7.4, Section 7.5, INV-SR-05, INV-SR-07, INV-SR-08

---

#### EVENT: COMPLAINT_ESCALATED

1. **Event name:** `COMPLAINT_ESCALATED`
2. **Authoritative emitter:** SRS
3. **Event class:** FACT
4. **Source OS:** Support & Resolution OS v1.0 Section 7.2
5. **Consumers:** projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.COMPLAINT_ESCALATED.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `complaint_id` | UUID | Yes | Canonical complaint identifier | SR OS v1.0 Section 4.1 |
| `connection_id` | UUID | Yes | Connection | SR OS v1.0 Section 2.1 |
| `task_id` | UUID | Yes | Task associated | SR OS v1.0 Section 4.3 |
| `escalation_tier` | Integer | Yes | Tier number. 1 = CSP supervisor. 2 = Platform takes ownership. | SR OS v1.0 Section 7.6 |
| `escalation_reason` | Enum: SLA_BREACH / ROUTING_FAILURE / CUSTOMER_DENIAL | Yes | Reason | SR OS v1.0 Section 7.6 |
| `escalated_at` | ISO-8601 UTC | Yes | Timestamp of ESCALATED state entry | SR OS v1.0 Section 4.1 |
| `complaint_resolution_elapsed_minutes` | Integer | Yes | Minutes elapsed on complaint resolution clock at escalation. Continuous from INTAKE. | SR OS v1.0 Section 4.2, INV-SR-16 |
| `prior_csp_task_status` | Enum: CLOSED_BY_ESCALATION / ACTIVE | Yes | CSP task status at escalation | SR OS v1.0 Section 7.6 |

10. **Required fields:** All fields required.
11. **Validation failures:** escalation_tier < 1 or > P95 -> reject. escalation_reason not in enum -> reject.
12. **Replay notes:** FACT. Use COMPLAINT_RECEIVED.received_at as clock origin, not complaint_resolution_elapsed_minutes.
13. **Version notes:** event_version = 1.
14. **Source references:** SR OS v1.0 Section 7.6, INV-SR-06, INV-SR-16

---

#### EVENT: COMPLAINT_RESOLVED

1. **Event name:** `COMPLAINT_RESOLVED`
2. **Authoritative emitter:** SRS
3. **Event class:** FACT
4. **Source OS:** Support & Resolution OS v1.0 Section 7.2
5. **Consumers:** projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.COMPLAINT_RESOLVED.v1`

8. **Base envelope:** Standard (Section 1)

9. **Payload fields:**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `complaint_id` | UUID | Yes | Canonical complaint identifier | SR OS v1.0 Section 4.1 |
| `connection_id` | UUID | Yes | Connection | SR OS v1.0 Section 2.1 |
| `task_id` | UUID | Yes | Task that produced the resolution | SR OS v1.0 Section 4.3 |
| `verification_method` | Enum: SYSTEM_VERIFIED / CUSTOMER_CONFIRMED / TIMEOUT_AUTO_RESOLVED | Yes | How resolution was confirmed | SR OS v1.0 Section 7.7 |
| `customer_verification_outcome` | Enum: CUSTOMER_CONFIRMED / CUSTOMER_UNVERIFIED / NOT_REQUIRED | Yes | Customer's response | SR OS v1.0 Section 7.7 |
| `resolved_at` | ISO-8601 UTC | Yes | Timestamp of RESOLVED state entry | SR OS v1.0 Section 4.1 |
| `verification_latency_minutes` | Integer | Yes | Minutes from verification start to resolution | SR OS v1.0 Section 7.3 |

10. **Required fields:** All fields required.
11. **Validation failures:** verification_method not in enum -> reject. customer_verification_outcome inconsistent with verification_method -> reject.
12. **Replay notes:** FACT. Quality OS treats all RESOLVED outcomes equally in v1. verification_method preserved for analytics.
13. **Version notes:** event_version = 1.
14. **Source references:** SR OS v1.0 Section 7.7, INV-SR-15

---

#### EVENT: COMPLAINT_RESOLUTION_SIGNAL

1. **Event name:** `COMPLAINT_RESOLUTION_SIGNAL`
2. **Authoritative emitter:** SRS
3. **Event class:** FACT
4. **Source OS:** Support & Resolution OS v1.0 Section 7.3
5. **Consumers:** Quality OS (primary -- Service Resolution domain), projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.COMPLAINT_RESOLUTION_SIGNAL.v1`

**Terminal signal note:** Emitted once per complaint on CLOSED or UNRESOLVABLE. Quality OS must receive this for every complaint that was not REDIRECTED. Per INV-SR-04 and SRS-ESR-04.

8. **Base envelope:** Standard (Section 1)

9. **Payload fields (locked schema -- OS amendment required to change):**

| Field | Type | Required | Description | Source |
|---|---|---|---|---|
| `complaint_id` | UUID | Yes | Canonical complaint identifier | SR OS v1.0 Section 7.3 |
| `connection_id` | UUID | Yes | Connection | SR OS v1.0 Section 7.3 |
| `zone_id` | UUID | Yes | Zone of the connection | SR OS v1.0 Section 7.3 |
| `csp_id` | UUID | Conditional | CSP assigned at resolution. Null if PLATFORM. | SR OS v1.0 Section 7.3 |
| `primary_class` | Enum: SERVICE_ISSUE / INSTALLATION_DEFECT / SYSTEM_ANOMALY | Yes | Primary classification | SR OS v1.0 Section 7.3 |
| `secondary_subtype` | String | Yes | Secondary subtype | SR OS v1.0 Section 7.3 |
| `resolution_outcome` | Enum: RESOLVED / UNRESOLVABLE | Yes | Terminal outcome | SR OS v1.0 Section 7.3 |
| `unresolvable_reason` | Enum: CUSTOMER_UNREACHABLE / CONNECTION_INACTIVE / INFRASTRUCTURE_UNAVAILABLE / MAX_ESCALATION_REACHED / null | Conditional | Required when UNRESOLVABLE | SR OS v1.0 Section 7.6 |
| `verification_method` | Enum: SYSTEM_VERIFIED / CUSTOMER_CONFIRMED / TIMEOUT_AUTO_RESOLVED / null | Conditional | Required when RESOLVED | SR OS v1.0 Section 7.3 |
| `customer_verification_outcome` | Enum: CUSTOMER_CONFIRMED / CUSTOMER_DENIED / CUSTOMER_UNVERIFIED / NOT_REQUIRED / null | Conditional | Required when RESOLVED | SR OS v1.0 Section 7.3 |
| `complaint_resolution_minutes` | Integer | Yes | INTAKE to RESOLVED -- continuous clock, never reset | SR OS v1.0 Section 7.3, INV-SR-16 |
| `escalation_count` | Integer | Yes | Number of escalation tiers triggered | SR OS v1.0 Section 7.3 |
| `verification_latency_minutes` | Integer | Conditional | Null if UNRESOLVABLE | SR OS v1.0 Section 7.3 |
| `intake_channel` | Enum: CUSTOMER_APP / CALL_CENTER / TELEMETRY / SOCIAL / FIELD | Yes | Original intake channel | SR OS v1.0 Section 7.3 |
| `executor_type` | Enum: CSP / PLATFORM | Yes | Executor who resolved | SR OS v1.0 Section 7.3 |
| `classified_at` | ISO-8601 UTC | Yes | Timestamp of CLASSIFIED state entry | SR OS v1.0 Section 7.3 |
| `resolved_at` | ISO-8601 UTC | Conditional | Null if UNRESOLVABLE | SR OS v1.0 Section 7.3 |
| `closed_at` | ISO-8601 UTC | Yes | Timestamp of CLOSED or UNRESOLVABLE state entry | SR OS v1.0 Section 7.3 |
| `lineage_id` | String | No | Root complaint_id if reopened per BDN-SR-04 | BDN-SR-04 |
| `is_reopen` | Boolean | Yes | True if reopened within P_SR_REOPEN_WINDOW | BDN-SR-04 |
| `reopen_count` | Integer | Yes | Number of reopens in this lineage | BDN-SR-04 |

10. **Required fields:** complaint_id, connection_id, zone_id, primary_class, secondary_subtype, resolution_outcome, complaint_resolution_minutes, escalation_count, intake_channel, executor_type, classified_at, closed_at, isReopen, reopenCount
11. **Conditional fields:** csp_id (null if PLATFORM), unresolvable_reason (when UNRESOLVABLE), verification_method (when RESOLVED), customer_verification_outcome (when RESOLVED), verification_latency_minutes (when RESOLVED), resolved_at (when RESOLVED), lineageId (present when isReopen = true)
12. **Validation failures:** resolution_outcome not in enum -> reject. unresolvable_reason absent when UNRESOLVABLE -> reject. verification_method absent when RESOLVED -> reject. complaint_resolution_minutes < 0 -> reject. csp_id present when executor_type = PLATFORM -> reject.
13. **Replay notes:** FACT. Terminal signal. complaint_resolution_minutes must be recomputed from COMPLAINT_RECEIVED.received_at during replay.
14. **Version notes:** event_version = 1. Schema locked per INV-SR-12.
15. **Source references:** SR OS v1.0 Section 7.3, INV-SR-04, INV-SR-12, INV-SR-13, INV-SR-18

---

#### EVENT: COMPLAINT_RECLASSIFIED_TO_PLATFORM

1. **Event name:** `COMPLAINT_RECLASSIFIED_TO_PLATFORM`
2. **Authoritative emitter:** SRS
3. **Event class:** FACT
4. **Source:** BDN-SR-03
5. **Consumers:** QS (remove from CSP SLA set), projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.COMPLAINT_RECLASSIFIED_TO_PLATFORM.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `complaint_id` | UUID | Yes | Unique identifier of the complaint being reclassified |
| `connection_id` | UUID | Yes | Connection associated with the complaint |
| `csp_id` | UUID | Yes | CSP originally assigned the complaint |
| `original_class` | Enum: SERVICE_ISSUE | Yes | Original complaint classification |
| `reclassified_to` | Enum: SYSTEM_ANOMALY | Yes | New classification after reclassification. Per SR OS v1.1 §7.3: reclassification target is SYSTEM_ANOMALY (platform-owned). |
| `evidence_method` | String | Yes | Method used to determine reclassification (e.g., telemetry, diagnostics) |
| `reclassified_at` | ISO-8601 UTC | Yes | Timestamp when reclassification occurred |

---

#### EVENT: FIRST_RESPONSE_MISSED

1. **Event name:** `FIRST_RESPONSE_MISSED`
2. **Authoritative emitter:** SRS
3. **Event class:** FACT
4. **Source:** BDN-SR-05
5. **Consumers:** QS only (advisory pattern signal). **ES is NOT a consumer — INV-SR-18 prohibits direct ES subscription. Enforcement receives via QS pattern detection only.**

**Glue Schema ID:** `wiom.FIRST_RESPONSE_MISSED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `complaint_id` | UUID | Yes | Unique identifier of the complaint with missed response |
| `connection_id` | UUID | Yes | Connection associated with the complaint |
| `csp_id` | UUID | Yes | CSP who missed the first response window |
| `response_window` | String | Yes | P156 value — configured first-response SLA window |
| `missed_at` | ISO-8601 UTC | Yes | Timestamp when the response window expired without response |

---

#### EVENT: TASK_AUTO_REASSIGNED

1. **Event name:** `TASK_AUTO_REASSIGNED`
2. **Authoritative emitter:** SRS
3. **Event class:** FACT
4. **Source:** BDN-SR-05

**Glue Schema ID:** `wiom.TASK_AUTO_REASSIGNED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `complaint_id` | UUID | Yes | Unique identifier of the complaint being reassigned |
| `connection_id` | UUID | Yes | Connection associated with the complaint |
| `original_csp_id` | UUID | Yes | CSP originally assigned the task |
| `new_csp_id` | UUID | Yes | CSP to whom the task is reassigned |
| `reassignment_reason` | Enum: NON_RESPONSE | Yes | Reason for automatic reassignment |
| `reassigned_at` | ISO-8601 UTC | Yes | Timestamp when reassignment occurred |

---

#### EVENT: PLATFORM_TAKEOVER_INITIATED

1. **Event name:** `PLATFORM_TAKEOVER_INITIATED`
2. **Authoritative emitter:** SRS
3. **Event class:** FACT
4. **Source:** BDN-SR-05

**Glue Schema ID:** `wiom.PLATFORM_TAKEOVER_INITIATED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `complaint_id` | UUID | Yes | Unique identifier of the complaint being taken over |
| `connection_id` | UUID | Yes | Connection associated with the complaint |
| `csp_id` | UUID | Yes | CSP from whom the platform is taking over |
| `takeover_reason` | Enum: CSP_NON_RESPONSE / NO_ELIGIBLE_CSP | Yes | Reason for platform takeover |
| `initiated_at` | ISO-8601 UTC | Yes | Timestamp when platform takeover was initiated |

---

### 3.12 Capability Intervention OS (CIS)

**Service:** Capability Intervention Service (CIS)
**OS:** CI OS v1.3 (LOCKED)
**Entity scope:** csp (csp_id) for all CIS events
**Events:** 7 (7 Facts)

> **Deregistration note:** CI_RESET_STARTED and CI_INTERVENTION_EXTENDED are NOT registered here. Both events were defined in CI OS v1.0/v1.1 but eliminated in CI OS v1.2. CI OS v1.2 removed the CAPABILITY_RESET and PROLONGED_INTERVENTION states respectively. These event names must not appear in build specs or routing tables.

**CIS-ESR-01 -- Enforcement firewall:** Enforcement OS must not use CI_RECOVERY_CONFIRMED or CI_EXIT_RECOMMENDED to drive enforcement posture directly. ES consumes CI_RECOVERY_CONFIRMED and emits RESET_CLEARED.

**CIS-ESR-02 -- Entity scope:** All CIS events use entity_scope = csp.

**CIS-ESR-03 -- intervention_id mandatory:** Every CIS event payload must include intervention_id for replay and idempotency.

---

#### EVENT: CI_INTERVENTION_PLAN_ASSIGNED

1. **Event name:** `CI_INTERVENTION_PLAN_ASSIGNED`
2. **Authoritative emitter:** CIS
3. **Event class:** FACT
4. **Consumers:** projection layer (non-required)
5. **Entity scope:** csp
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.CI_INTERVENTION_PLAN_ASSIGNED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `intervention_id` | UUID | Yes | Intervention record identifier |
| `csp_id` | UUID | Yes | |
| `intervention_types` | Array[Enum] | Yes | Assigned types: TECHNICAL_TRAINING / DIAGNOSTIC_HELP / INFRASTRUCTURE_SUPPORT / ROUTING_TAPER / SUPERVISED_RECOVERY / FINANCIAL_SUPPORT |
| `financial_support_amount` | Integer (paise) | Conditional | Null if FINANCIAL_SUPPORT not in intervention_types. |
| `financial_support_cap` | Integer (paise) | Conditional | P103 x compliant_bonus_ceiling. Null if not applicable. |
| `support_eligibility_reason` | String | Yes | Reason financial support is or is not applicable |
| `assigned_at` | ISO-8601 UTC | Yes | |

---

#### EVENT: CI_ROUTING_TAPER_ACTIVE

1. **Event name:** `CI_ROUTING_TAPER_ACTIVE`
2. **Authoritative emitter:** CIS
3. **Event class:** FACT
4. **Consumers:** D&A OS (primary), projection layer (non-required)
5. **Entity scope:** csp
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.CI_ROUTING_TAPER_ACTIVE.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `intervention_id` | UUID | Yes | |
| `csp_id` | UUID | Yes | |
| `routing_exposure_cap_ratio` | Decimal (0.0-1.0) | Yes | P102 value. Example: 0.30 = 30% of normal rate. |
| `scope` | String (constant) | Yes | Always "NEW_ASSIGNMENTS_ONLY" |
| `scope_type` | Enum: ZONE/PLATFORM | Yes | ZONE = apply taper only to listed zones. PLATFORM = all zones. |
| `zone_ids` | Array[UUID] | Conditional | Required when scopeType=ZONE. Zone IDs where taper applies. |
| `effective_at` | ISO-8601 UTC | Yes | |

**D&A OS consumption rule:** On receiving this event, DAS limits new connection assignment offers to routing_exposure_cap_ratio x normal rate. Existing connections unaffected.

---

#### EVENT: CI_ROUTING_TAPER_LIFTED

1. **Event name:** `CI_ROUTING_TAPER_LIFTED`
2. **Authoritative emitter:** CIS
3. **Event class:** FACT
4. **Consumers:** D&A OS (primary), projection layer (non-required)
5. **Entity scope:** csp
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.CI_ROUTING_TAPER_LIFTED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `intervention_id` | UUID | Yes | |
| `csp_id` | UUID | Yes | |
| `scope_type` | Enum: ZONE/PLATFORM | Yes | ZONE = apply taper only to listed zones. PLATFORM = all zones. |
| `zone_ids` | Array[UUID] | Conditional | Required when scopeType=ZONE. Zone IDs where taper applies. |
| `lifted_at` | ISO-8601 UTC | Yes | |

**D&A OS consumption rule:** On receiving this event, DAS restores normal assignment rate.

---

#### EVENT: CI_SUPPORT_DISBURSEMENT_APPROVED

1. **Event name:** `CI_SUPPORT_DISBURSEMENT_APPROVED`
2. **Authoritative emitter:** CIS
3. **Event class:** FACT
4. **Consumers:** Compensation OS (primary)
5. **Entity scope:** csp
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.CI_SUPPORT_DISBURSEMENT_APPROVED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `intervention_id` | UUID | Yes | |
| `csp_id` | UUID | Yes | |
| `support_amount` | Integer (paise) | Yes | Approved disbursement <= P103 x compliant_bonus_ceiling |
| `support_type` | String (constant) | Yes | Always "INTERVENTION_SUPPORT" |
| `approved_at` | ISO-8601 UTC | Yes | |

**Compensation OS consumption rule:** Creates INTERVENTION_SUPPORT disbursement record. Distinct from bonus and carry-fee.

---

#### EVENT: CI_RECOVERY_CONFIRMED

1. **Event name:** `CI_RECOVERY_CONFIRMED`
2. **Authoritative emitter:** CIS
3. **Event class:** FACT
4. **Consumers:** Enforcement OS (primary -- emits RESET_CLEARED), projection layer (non-required)
5. **Entity scope:** csp
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.CI_RECOVERY_CONFIRMED.v1`

**Note:** Terminal success event. CIS emits this; ES consumes it and emits RESET_CLEARED.

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `intervention_id` | UUID | Yes | |
| `csp_id` | UUID | Yes | |
| `consecutive_compliant_cycles` | Integer | Yes | P106 cycles achieved |
| `recovery_confirmed_at` | ISO-8601 UTC | Yes | |

---

#### EVENT: CI_EXIT_RECOMMENDED

1. **Event name:** `CI_EXIT_RECOMMENDED`
2. **Authoritative emitter:** CIS
3. **Event class:** FACT
4. **Consumers:** Exit OS (primary), projection layer (non-required)
5. **Entity scope:** csp
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.CI_EXIT_RECOMMENDED.v1`

**Note:** Terminal failure event. CIS recommends exit; Exit OS executes.

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `intervention_id` | UUID | Yes | |
| `csp_id` | UUID | Yes | |
| `exit_reason` | Enum: NON_COMPLIANT_PERSISTENT / INTERVENTION_FAILED / REPEATED_RELAPSE | Yes | Why exit is recommended |
| `intervention_duration_cycles` | Integer | Yes | Total cycles elapsed during intervention |
| `final_quality_state` | Enum: AT_RISK / NON_COMPLIANT | Yes | Quality OS state at recommendation |
| `recommended_at` | ISO-8601 UTC | Yes | |

---

#### EVENT: CI_TERMINATED_BY_EXIT

1. **Event name:** `CI_TERMINATED_BY_EXIT`
2. **Authoritative emitter:** CIS
3. **Event class:** FACT
4. **Source:** CI OS v1.2 Section 7.2
5. **Consumers:** XS (req), ES (req — enforcement lifecycle cleanup), CS (req — compensation lifecycle cleanup), projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.CI_TERMINATED_BY_EXIT.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `intervention_id` | UUID | Yes | CI intervention being terminated |
| `csp_id` | UUID | Yes | CSP whose intervention is terminated by exit |
| `exit_type` | Enum: VOLUNTARY | Yes | Type of exit that triggered termination |
| `support_disbursed_total` | Integer (paise) | Yes | Total support amount disbursed during the intervention |
| `taper_lifted` | Boolean | Yes | Always true — taper restriction lifted on exit |
| `terminated_at` | ISO-8601 UTC | Yes | Timestamp when intervention was terminated |

**Governance:** Exit supersedes CI. Always. P10 governs. No clawback on disbursed support.

---

### 3.13 Quality OS -- Additional Events

**Events added by v2.6 and v2.7:**

---

#### EVENT: EVALUATION_CYCLE_CLOSED

1. **Event name:** `EVALUATION_CYCLE_CLOSED`
2. **Authoritative emitter:** QS (Quality Service)
3. **Event class:** FACT
4. **Source:** Scaffold v2.1 Appendix A Section A.1 -- Evaluation checkpoint
5. **Consumers:** ES (Enforcement Service -- primary), CS (Compensation Service -- required), projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.EVALUATION_CYCLE_CLOSED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose evaluation cycle is complete |
| `cycle_id` | String | Yes | Canonical cycle identifier per Scaffold Section 3.1 format |
| `domain_results` | Array[Object] | Yes | Per-domain evaluation: `[{ domain, state (COMPLIANT/AT_RISK/NON_COMPLIANT/INSUFFICIENT_DATA/SUSPENDED/NOT_EVALUABLE_ZERO_BASE), score, measurement_window_start, measurement_window_end }]` |
| `overall_quality_state` | Enum: COMPLIANT / AT_RISK / NON_COMPLIANT / RECOVERY / NOT_EVALUABLE_ZERO_BASE / INSUFFICIENT_DATA | Yes | Composite quality state for the cycle |
| `pull_ratio` | Decimal | Yes | System health metric for this cycle |
| `closed_at` | ISO-8601 UTC | Yes | Timestamp of cycle closure |

**Governance rules:**
- **Economic authority:** EVALUATION_CYCLE_CLOSED is the sole economically authoritative quality signal.
- **Enforcement blocking:** Enforcement consequence logic waits for this event.
- **Quality OS v1.8 chain:** Incorporates SERVICE_RESOLUTION domain results fed by COMPLAINT_RESOLUTION_SIGNAL from SRS.

---

#### EVENT: TELEMETRY_RELIABILITY_BREACH

1. **Event name:** `TELEMETRY_RELIABILITY_BREACH`
2. **Authoritative emitter:** QS
3. **Event class:** FACT
4. **Source:** BDN-QU-01
5. **Consumers:** ES (Enforcement -- pattern input)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.TELEMETRY_RELIABILITY_BREACH.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP with telemetry reliability issue |
| `gap_count` | Integer | Yes | Number of telemetry gaps in measurement window |
| `gap_tolerance` | String | Yes | P124 value applied |
| `evaluation_window` | String | Yes | Window in which gaps occurred |
| `breached_at` | ISO-8601 UTC | Yes | |

---

#### EVENT: COMPLAINT_VOLUME_ANOMALY_FLAG

1. **Event name:** `COMPLAINT_VOLUME_ANOMALY_FLAG`
2. **Authoritative emitter:** QS
3. **Event class:** FACT
4. **Source:** BDN-QU-03
5. **Consumers:** projection layer (non-required)/Visibility ONLY. NOT Enforcement. NOT SLA.
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.COMPLAINT_VOLUME_ANOMALY_FLAG.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP with complaint volume anomaly |
| `zone_id` | String | Yes | Zone where anomaly was detected |
| `current_volume` | Integer | Yes | Current complaint volume (0 indicates zero complaints) |
| `historical_baseline` | Integer | Yes | Historical baseline complaint volume for comparison |
| `anomaly_detected_at` | ISO-8601 UTC | Yes | Timestamp when the anomaly was detected |

**Governance:** Visibility only. Must not influence enforcement or SLA.

---

#### EVENT: CUSTOMER_RATING_SUBMITTED

1. **Event name:** `CUSTOMER_RATING_SUBMITTED`
2. **Authoritative emitter:** QS (via Customer App surface)
3. **Event class:** FACT
4. **Source:** BDN-QU-04
5. **Consumers:** QS (COMPLAINT_EXPERIENCE domain), projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.CUSTOMER_RATING_SUBMITTED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection being rated |
| `customer_id` | UUID | Yes | Customer who submitted the rating |
| `csp_id` | UUID | Yes | CSP being rated |
| `zone_id` | String | Yes | Zone of the rated connection |
| `rating` | Integer (1-5) | Yes | Customer satisfaction rating |
| `submitted_at` | ISO-8601 UTC | Yes | Timestamp when rating was submitted |

---

#### EVENT: QUAL_STATE_RECOVERY

1. **Event name:** `QUAL_STATE_RECOVERY`
2. **Authoritative emitter:** QS
3. **Event class:** FACT
4. **Source:** ISS-QS-02 / ISS-ENF-01 (Pristine Audit)
5. **Consumers:** ES (hold enforcement consequence during recovery)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.QUAL_STATE_RECOVERY.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP entering quality state recovery |
| `recovering_from` | Enum: NON_COMPLIANT / AT_RISK | Yes | Quality state the CSP is recovering from |
| `recovery_cycle_count` | Integer | Yes | Number of recovery cycles required |
| `recovery_started_at` | ISO-8601 UTC | Yes | Timestamp when recovery period started |

**Governance:** Enforcement OS pauses consequence progression while QUAL_STATE_RECOVERY is active.

---

#### EVENT: TELEMETRY_SNAPSHOT_AVAILABLE

1. **Event name:** `TELEMETRY_SNAPSHOT_AVAILABLE`
2. **Authoritative emitter:** NS3 (telemetry-pipeline-svc) — named surface, not an OS service
3. **Event class:** FACT
4. **Entity scope:** csp
5. **Consumers:** QS (req)
6. **Partition key:** csp_id

**Glue Schema ID:** `wiom.TELEMETRY_SNAPSHOT_AVAILABLE.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose telemetry snapshot is available |
| `zone_id` | String | Yes | Zone of the snapshot |
| `evaluation_window_start` | ISO-8601 UTC | Yes | Start of evaluation window |
| `evaluation_window_end` | ISO-8601 UTC | Yes | End of evaluation window |
| `connections` | Array[Object] (max 100) | Yes | Connection telemetry: `[{ connectionId, uptimePct, avgSpeedMbps, avgLatencyMs, measurementCount }]` |

---

### 3.14 D&A OS -- Additional Events (BDN v2.7)

---

#### EVENT: LOW_CONVERSION_PATTERN_DETECTED

1. **Event name:** `LOW_CONVERSION_PATTERN_DETECTED`
2. **Authoritative emitter:** DAS
3. **Event class:** FACT
4. **Source:** BDN-DA-01
5. **Consumers:** ES (pattern engine input)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.LOW_CONVERSION_PATTERN_DETECTED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP with low conversion pattern |
| `zone_id` | String | Yes | Zone where low conversion was detected |
| `eval_window` | String | Yes | Evaluation window for the conversion measurement |
| `offers_claimed` | Integer | Yes | Number of offers claimed in the evaluation window |
| `installs_confirmed` | Integer | Yes | Number of installs confirmed in the evaluation window |
| `conversion_rate` | Decimal | Yes | Computed conversion rate (installs / offers) |
| `min_sample` | Integer | Yes | P138 value — minimum sample size threshold |
| `min_conversion` | Decimal | Yes | P139 value — minimum conversion rate threshold |
| `detected_at` | ISO-8601 UTC | Yes | Timestamp when pattern was detected |

---

#### EVENT: SINGLE_PROVIDER_CONTINUITY_ACTIVE

1. **Event name:** `SINGLE_PROVIDER_CONTINUITY_ACTIVE`
2. **Authoritative emitter:** DAS
3. **Event class:** FACT
4. **Source:** BDN-DA-02
5. **Consumers:** CCS, projection layer (non-required)
6. **Entity scope:** zone
7. **Partition key:** zone_id

**Glue Schema ID:** `wiom.SINGLE_PROVIDER_CONTINUITY_ACTIVE.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Zone where single-provider continuity is active |
| `csp_id` | UUID | Yes | CSP designated as the single provider |
| `continuity_cap` | Integer | Yes | Continuity cap value (P46 x P140) |
| `effective_at` | ISO-8601 UTC | Yes | Timestamp when continuity cap became effective |

---

#### EVENT: ZONE_SUPPLY_DEFICIT_SIGNAL

1. **Event name:** `ZONE_SUPPLY_DEFICIT_SIGNAL`
2. **Authoritative emitter:** DAS
3. **Event class:** FACT
4. **Source:** BDN-DA-02
5. **Consumers:** CCS (primary -- state transition trigger), DAS (feedback), projection layer (non-required)
6. **Entity scope:** zone
7. **Partition key:** zone_id

**Glue Schema ID:** `wiom.ZONE_SUPPLY_DEFICIT_SIGNAL.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Zone with supply deficit |
| `eligible_csp_count` | Integer | Yes | Number of eligible CSPs in the zone |
| `trigger_reason` | Enum: SINGLE_PROVIDER | Yes | Reason for the deficit signal |
| `signaled_at` | ISO-8601 UTC | Yes | Timestamp when deficit was signaled |

**Governance:** State transition trigger in Capacity OS -- not a notification.

---

#### EVENT: P46_BREACH_BY_CONTINUITY

1. **Event name:** `P46_BREACH_BY_CONTINUITY`
2. **Authoritative emitter:** DAS
3. **Event class:** FACT
4. **Source:** BDN-CA-02
5. **Consumers:** CCS, projection layer (non-required)
6. **Entity scope:** zone
7. **Partition key:** zone_id

**Glue Schema ID:** `wiom.P46_BREACH_BY_CONTINUITY.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Zone where P46 breach occurred |
| `csp_id` | UUID | Yes | CSP whose connections breached the cap |
| `current_count` | Integer | Yes | Current connection count exceeding the cap |
| `cap_value` | Integer | Yes | P46 value — maximum connections per CSP per zone |
| `breach_reason` | Enum: CONTINUITY_EXCEPTION | Yes | Reason for the breach (continuity allocation caused it) |
| `breached_at` | ISO-8601 UTC | Yes | Timestamp when breach was detected |

---

#### EVENT: EMERGENCY_OVERRIDE_ACTIVATED

1. **Event name:** `EMERGENCY_OVERRIDE_ACTIVATED`
2. **Authoritative emitter:** DAS
3. **Event class:** FACT
4. **Source:** BDN-DA-04
5. **Consumers:** projection layer (non-required)

**Glue Schema ID:** `wiom.EMERGENCY_OVERRIDE_ACTIVATED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `override_id` | UUID | Yes | Unique identifier of the emergency override |
| `zone_id` | String | Yes | Zone where override is activated |
| `reason` | String | Yes | Reason for the emergency override |
| `authorized_by` | Array[String] | Yes | List of authorizers who approved the override |
| `expires_at` | ISO-8601 UTC | Yes | P143 value — override expiration timestamp |
| `activated_at` | ISO-8601 UTC | Yes | Timestamp when override was activated |

---

#### EVENT: EMERGENCY_OVERRIDE_EXPIRED

1. **Event name:** `EMERGENCY_OVERRIDE_EXPIRED`
2. **Authoritative emitter:** DAS
3. **Event class:** FACT
4. **Source:** BDN-DA-04
5. **Consumers:** projection layer (non-required)

**Glue Schema ID:** `wiom.EMERGENCY_OVERRIDE_EXPIRED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `override_id` | UUID | Yes | Unique identifier of the expired override |
| `zone_id` | String | Yes | Zone where override expired |
| `expired_at` | ISO-8601 UTC | Yes | Timestamp when the override expired |

---

#### EVENT: REMEDIATION_PLAN_SUBMITTED

1. **Event name:** `REMEDIATION_PLAN_SUBMITTED`
2. **Authoritative emitter:** DAS (Demand & Allocation Service)
3. **Event class:** FACT
4. **Entity scope:** zone
5. **Consumers:** CCS (req — remediation deadline tracking)
6. **Partition key:** zone_id

**Glue Schema ID:** `wiom.REMEDIATION_PLAN_SUBMITTED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `zone_id` | String | Yes | Zone for which remediation plan is submitted |
| `csp_id` | UUID | Yes | CSP submitting remediation |
| `plan_reference` | String | Yes | Reference ID of the remediation plan |
| `submission_timestamp` | ISO-8601 UTC | Yes | When plan was submitted |

---

### 3.15 Onboarding Service Events (BDN v2.7)

---

#### EVENT: CSP_REENTRY_EVALUATED

1. **Event name:** `CSP_REENTRY_EVALUATED`
2. **Authoritative emitter:** Onboarding Service
3. **Event class:** FACT
4. **Source:** BDN-EX-02
5. **Consumers:** projection layer (non-required)
6. **Entity scope:** csp
7. **Partition key:** csp_id

**Glue Schema ID:** `wiom.CSP_REENTRY_EVALUATED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | Applicant CSP |
| `prior_exit_ref` | UUID | Yes | Reference to prior exit record |
| `evaluation_result` | Enum: APPROVED/DENIED | Yes | |
| `denial_reason` | Enum | Conditional | Required when DENIED. COOLOFF_ACTIVE/INTEGRITY_BAN/ELIGIBILITY_FAILED |
| `evaluated_at` | ISO-8601 UTC | Yes | |

---

#### EVENT: CSP_REENTRY_APPROVED

1. **Event name:** `CSP_REENTRY_APPROVED`
2. **Authoritative emitter:** Onboarding Service
3. **Event class:** FACT
4. **Source:** BDN-EX-02

**Glue Schema ID:** `wiom.CSP_REENTRY_APPROVED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose re-entry was approved |
| `prior_exit_ref` | UUID | Yes | Reference to the prior exit record |
| `approved_at` | ISO-8601 UTC | Yes | Timestamp when re-entry was approved |
| `conditions` | Array[String] | Yes | Conditions attached to the re-entry approval |

---

#### EVENT: CSP_REENTRY_DENIED

1. **Event name:** `CSP_REENTRY_DENIED`
2. **Authoritative emitter:** Onboarding Service
3. **Event class:** FACT
4. **Source:** BDN-EX-02

**Glue Schema ID:** `wiom.CSP_REENTRY_DENIED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `csp_id` | UUID | Yes | CSP whose re-entry was denied |
| `prior_exit_ref` | UUID | Yes | Reference to the prior exit record |
| `denial_reason` | Enum: COOLOFF_ACTIVE / INTEGRITY_BAN / ELIGIBILITY_FAILED | Yes | Reason for re-entry denial |
| `is_permanent` | Boolean | Yes | ONB's classification: true if denial can never be resolved (permanent exclusion) |
| `denied_at` | ISO-8601 UTC | Yes | Timestamp when re-entry was denied |

---

### 3.16 SRS Health Events (BDN v2.7)

---

#### EVENT: SRS_HEALTHY_WINDOW_CONFIRMED

1. **Event name:** `SRS_HEALTHY_WINDOW_CONFIRMED`
2. **Authoritative emitter:** SRS
3. **Event class:** FACT
4. **Source:** BDN-QU-03
5. **Consumers:** QS (SR domain pipeline health gate)
6. **Entity scope:** system
7. **Partition key:** event_id

**Glue Schema ID:** `wiom.SRS_HEALTHY_WINDOW_CONFIRMED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `window_start` | ISO-8601 UTC | Yes | Start of the health evaluation window |
| `window_end` | ISO-8601 UTC | Yes | End of the health evaluation window |
| `healthy` | Boolean | Yes | Whether the SRS pipeline was healthy during the window |
| `confirmation_method` | String | Yes | Method used to confirm health status |

---

### 3.17 Visibility OS Events (BDN v2.7)

---

#### EVENT: SYSTEM_CHANGE_NOTICE

1. **Event name:** `SYSTEM_CHANGE_NOTICE`
2. **Authoritative emitter:** NS4 (config-svc) — governance/config surface
3. **Event class:** FACT
4. **Source:** BDN-VIS-01

**Glue Schema ID:** `wiom.SYSTEM_CHANGE_NOTICE.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `notice_id` | UUID | Yes | Unique identifier of the system change notice |
| `change_type` | String | Yes | Type of system change being communicated |
| `description` | String | Yes | Human-readable description of the change |
| `effective_at` | ISO-8601 UTC | Yes | Timestamp when the change takes effect |
| `notice_buffer` | String | Yes | P164 value — minimum advance notice period |
| `published_at` | ISO-8601 UTC | Yes | Timestamp when notice was published |

---

#### EVENT: CHANGE_ACKNOWLEDGED

1. **Event name:** `CHANGE_ACKNOWLEDGED`
2. **Authoritative emitter:** NS4 (config-svc) — governance/config surface
3. **Event class:** FACT
4. **Entity scope:** csp
5. **Partition key:** csp_id

**Glue Schema ID:** `wiom.CHANGE_ACKNOWLEDGED.v1`
6. **Source:** BDN-VIS-01

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `notice_id` | UUID | Yes | Reference to the system change notice being acknowledged |
| `csp_id` | UUID | Yes | CSP who acknowledged the change |
| `acknowledged_at` | ISO-8601 UTC | Yes | Timestamp when CSP acknowledged the change |

---

### 3.18 Customer Access Entitlement OS (CAEO v1.0)

**Service:** Customer Access Entitlement Service (CAES)

---

#### EVENT: CAEO_ACCESS_STATE_CHANGED

1. **Event name:** `CAEO_ACCESS_STATE_CHANGED`
2. **Authoritative emitter:** CAES (Customer Access Entitlement Service)
3. **Event class:** FACT
4. **Source:** CAEO v1.0 Section 6
5. **Consumers:** SRS (required), projection layer (non-required)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.CAEO_ACCESS_STATE_CHANGED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection whose access state changed |
| `customer_id` | UUID | Yes | Customer associated with the connection |
| `previous_state` | Enum: ENABLED / BLOCKED / BLOCKED_BY_SUPPLY | Yes | Access state before the transition |
| `new_state` | Enum: ENABLED / BLOCKED / BLOCKED_BY_SUPPLY | Yes | Access state after the transition |
| `transition_reason` | String | Yes | Reason for the state transition |
| `entitlement_end` | ISO-8601 UTC or null | Yes | End of current entitlement period, or null if not applicable |
| `transitioned_at` | ISO-8601 UTC | Yes | Timestamp when the access state changed |

---

#### EVENT: CUSTOMER_ENTITLEMENT_EXTENDED

1. **Event name:** `CUSTOMER_ENTITLEMENT_EXTENDED`
2. **Authoritative emitter:** CAES
3. **Event class:** FACT
4. **Source:** CAEO v1.0 Section 6 T7

**Glue Schema ID:** `wiom.CUSTOMER_ENTITLEMENT_EXTENDED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection whose entitlement was extended |
| `customer_id` | UUID | Yes | Customer associated with the connection |
| `original_end` | ISO-8601 UTC | Yes | Original entitlement end timestamp |
| `extended_end` | ISO-8601 UTC | Yes | New entitlement end timestamp after extension |
| `cumulative_disruption_seconds` | Integer | Yes | Total disruption seconds that triggered the extension |
| `extension_threshold` | String | Yes | P166 value — disruption threshold for entitlement extension |
| `extended_at` | ISO-8601 UTC | Yes | Timestamp when entitlement was extended |

---

### 3.19 Customer Recharge Validator (CRV-SPEC-01)

**Service:** CUSTOMER_RECHARGE_VALIDATOR

---

#### EVENT: CUSTOMER_RECHARGE_CONFIRMED

1. **Event name:** `CUSTOMER_RECHARGE_CONFIRMED`
2. **Authoritative emitter:** CUSTOMER_RECHARGE_VALIDATOR
3. **Event class:** FACT
4. **Source:** CRV-SPEC-01 Section 4
5. **Consumers:** CAES (primary)
6. **Entity scope:** connection
7. **Partition key:** connection_id

**Glue Schema ID:** `wiom.CUSTOMER_RECHARGE_CONFIRMED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection for which recharge was confirmed |
| `customer_id` | UUID | Yes | Customer who made the recharge |
| `plan_id` | String | Yes | Identifier of the plan purchased |
| `amount_paise` | Integer | Yes | Payment amount in paise |
| `entitlement_start` | ISO-8601 UTC | Yes | Start of the entitlement period |
| `entitlement_end` | ISO-8601 UTC | Yes | End of the entitlement period |
| `gateway_transaction_id` | String | Yes | Payment gateway transaction reference |
| `confirmed_at` | ISO-8601 UTC | Yes | Timestamp when recharge was confirmed |

---

#### EVENT: CUSTOMER_RECHARGE_EXPIRED

1. **Event name:** `CUSTOMER_RECHARGE_EXPIRED`
2. **Authoritative emitter:** CUSTOMER_RECHARGE_VALIDATOR
3. **Event class:** FACT
4. **Source:** CRV-SPEC-01 Section 4
5. **Consumers:** CAES (primary)

**Glue Schema ID:** `wiom.CUSTOMER_RECHARGE_EXPIRED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection whose recharge expired |
| `customer_id` | UUID | Yes | Customer associated with the connection |
| `expired_entitlement_end` | ISO-8601 UTC | Yes | Entitlement end timestamp that has now expired |
| `detected_at` | ISO-8601 UTC | Yes | Timestamp when expiry was detected |

---

#### EVENT: CUSTOMER_PAYMENT_REVERSED

1. **Event name:** `CUSTOMER_PAYMENT_REVERSED`
2. **Authoritative emitter:** CUSTOMER_RECHARGE_VALIDATOR
3. **Event class:** FACT
4. **Source:** CRV-SPEC-01 Section 4
5. **Consumers:** CAES (primary)

**Glue Schema ID:** `wiom.CUSTOMER_PAYMENT_REVERSED.v1`

**Payload fields:**

| Field | Type | Required | Description |
|---|---|---|---|
| `connection_id` | UUID | Yes | Connection affected by the payment reversal |
| `customer_id` | UUID | Yes | Customer whose payment was reversed |
| `original_transaction_id` | String | Yes | Reference to the original payment transaction |
| `reversal_reason` | Enum: CHARGEBACK / FRAUD / GATEWAY_ERROR | Yes | Reason for the payment reversal |
| `reversed_at` | ISO-8601 UTC | Yes | Timestamp when payment was reversed |

---

## Section 4: Event Count Summary

| Source | Event Count | Classes |
|---|---|---|
| Connection Lifecycle OS (CLS) | 9 | 7 Facts, 2 Internal |
| Demand & Allocation OS (DAS) | 12 | 12 Facts |
| Quality OS (QS) | 8 | 8 Facts |
| Exit OS (XS) | 9 | 4 Commands, 5 Facts |
| Capacity & Coverage OS (CCS) | 22 | 20 Facts, 2 Projections |
| RECHARGE_VALIDATOR | 2 | 2 Facts |
| Compensation OS (CS) | 7 | 7 Facts |
| Enforcement OS (ES) | 4 | 4 Facts |
| Asset Custody OS (ACS) | 12 | 12 Facts |
| Payment & Settlement OS (PS) | 7 | 5 Facts, 1 Internal, 1 (ASSET_LIABILITY_SETTLED in ACS §3.9) |
| Support & Resolution OS (SRS) | 11 | 11 Facts |
| Capability Intervention OS (CIS) | 7 | 7 Facts |
| Onboarding Service | 3 | 3 Facts |
| Customer Access Entitlement (CAES) | 2 | 2 Facts |
| Customer Recharge Validator (CRV) | 3 | 3 Facts |
| SRS Health (system-scoped) | 1 | 1 Fact |
| Visibility OS (config/SPR layer) | 2 | 2 Facts |
| Quality OS (additional system-scoped) | 5 | 5 Facts |
| Enforcement OS (system-scoped) | 1 | 1 Fact |
| D&A OS (additional) | 6 | 6 Facts |
| telemetry-pipeline-svc | 1 | 1 Fact |
| NS5 (strategy-ops-svc) | 1 | 1 Fact |
| **Total** | **122** | **113 Facts, 3 Internal, 4 Commands, 2 Projections** |

---

## Section 5: Cross-Registry Constraints

**Base envelope precedence note:** If a payload field duplicates an envelope field with the same name, the envelope field is authoritative.

**Command idempotency note:** All Command-class events must carry sufficient fields for consuming services to implement idempotency checks (EC-02).

**Suppression boundary note:** Suppression is enforced at the projection layer (VM-07), not here.

**No engineering additions note:** Engineering may not add fields to canonical event payloads without a registry amendment.

---

## Section 6: Schema Evolution Rules

**SEV-01 -- Additive changes only:** Fields may be added as optional fields only. Adding a required field requires the Section 7 amendment process.

**SEV-02 -- No removals or renames without amendment:** Requires registry amendment plus migration window.

**SEV-03 -- Consumer tolerance:** Consumers must ignore unknown fields.

**SEV-04 -- event_version increment:** When a field is added, event_version increments by 1.

**SEV-05 -- Envelope fields are immutable:** Require a Runtime Architecture amendment to change.

---

## Section 7: Amendment Rules

1. **Adding an optional field to an existing event:** ESR amendment (minor version bump).
2. **Adding a required field:** ESR amendment + migration window.
3. **Removing or renaming a field:** ESR amendment + migration window. Breaking change.
4. **Adding a new event:** Runtime Architecture amendment first, then ESR amendment.
5. **Changing event class:** Not permitted. Fixed at emission (EC-04).
6. **Changing the base envelope:** Runtime Architecture amendment required.

---

## Section 8: Version History

| Version | Date | Status | Changes |
|---|---|---|---|
| v1.0 | 2026-03-07 | LOCKED | Initial registry. 29 canonical events across 6 sources. Universal base envelope locked (10 fields). 23 Facts, 4 Commands, 2 Projections. |
| v1.1 | 2026-03-07 | LOCKED | correlation_id tightened. event_class uppercase enforced. entity_id typing split. Schema Evolution Rules (SEV-01 through SEV-05) added. |
| v1.2 | 2026-03-07 | LOCKED | Six fixes: correlation_id ordering corrected, BE-02 added, consumer definition note, CSP_ZONE_ELIGIBILITY scope corrected to zone. |
| v1.3 | 2026-03-07 | LOCKED | ESR-01 through ESR-13 named invariants. Entity Scope Mapping table and Idempotency Keys table added. |
| v1.4 | 2026-03-07 | LOCKED | correlation_id restored to base envelope table. Consumer references converted to service abbreviations. |
| v1.5 | 2026-03-07 | LOCKED | ET-03 correction, system scope partition key rationale, formatting normalization. |
| v1.6 | 2026-03-07 | LOCKED | Status DRAFT to LOCKED. Stale RA references corrected. CL_STATE_CHANGED consumer clarified. |
| v1.7 | 2026-03-07 | LOCKED | RECHARGE_CONFIRMED duplicate merged. BE-02 numbered. |
| v1.8 | 2026-03-07 | LOCKED | CL_CONNECTION_DEACTIVATED consumer wording. RA dependency to v1.8. |
| v1.9 | 2026-03-07 | LOCKED | QUAL_STATE_COMPLIANT added. QS 2 to 3 events. Total 29 to 30. |
| v2.0 | 2026-03-07 | LOCKED | COMP_ENTITLEMENT_UPDATED, COMP_SETTLEMENT_STATUS_UPDATED, ENFORCEMENT_POSTURE_UPDATED added. Total 30 to 33. |
| v2.1 | 2026-03-07 | LOCKED | asset entity scope added. Section 3.8 ACS added -- 5 canonical ACS events. Count 33 to 38. OI-RMS-03 resolved. |
| v2.2 | March 2026 | LOCKED | COMP_CONNECTION_CREDIT_ISSUED + DEPOSIT_BALANCE_UPDATED added. Count 38 to 40. (34 Facts, 4 Commands, 2 Projections). |
| v2.2.1 | March 2026 | LOCKED | DEPOSIT_BALANCE_UPDATED cash_status enum: LEDGER_ONLY replaced by PENDING_SETTLEMENT. |
| v2.2.2 | March 2026 | LOCKED | credit_sequence ordering scope tightened to globally monotonic per csp_id. Idempotency note added. |
| v2.2.3 | March 2026 | LOCKED | correction_ref field added to DEPOSIT_BALANCE_UPDATED. |
| v2.3 | March 2026 | LOCKED | CUSTOMER_INSTALLATION_CONFIRMED added (CLS emitter, Customer App originating surface, T2 gate). parallel_install_warning and existing_csp_id added to CL_CONNECTION_REQUESTED. Trigger Ownership Rule v1.0 recorded. Count 40 to 41. |
| v2.4 | March 15, 2026 | LOCKED | 6 SRS canonical events (COMPLAINT_RECEIVED through COMPLAINT_RESOLUTION_SIGNAL). Count 41 to 47. (41 Facts, 4 Commands, 2 Projections). |
| v2.5 | March 15, 2026 | LOCKED | CAPABILITY_RESET_TRIGGERED (ES) + 8 CIS events. Count 47 to 56. (50 Facts, 4 Commands, 2 Projections). |
| v2.6 | March 16, 2026 | LOCKED | Authority-layer sync. 2 governance formalization (SETTLEMENT_LOCKED, EVALUATION_CYCLE_CLOSED) + 1 cross-OS completion (COMP_INTERVENTION_SUPPORT_CREATED) + 5 AC v1.4 ordering events. Count 56 to 64. (58 Facts, 4 Commands, 2 Projections). |
| v2.7 | March 19, 2026 | LOCKED | BDN v2.4 resolution. +54 events across BDN gap closures, CAEO/CRV-SPEC-01, Exit/Capacity canonical events, and pristine audit fixes. Count 64 to 118. (112 Facts, 4 Commands, 2 Projections). |
| v2.8 | March 20, 2026 | LOCKED | Consumer alignment with Scaffold v2.7. Replaced "RMS" with "projection layer (non-required)" in all consumer lists. SYSTEM_CHANGE_NOTICE and CHANGE_ACKNOWLEDGED emitter reassigned from RMS to config/SPR layer. No event additions/removals. Event count unchanged at 118. |
| v2.8.1 | March 22, 2026 | LOCKED | CUSTOMER_INSTALLATION_CONFIRMED removed (Decision 2 — execution surface input, not a canonical cross-service event). CLS events 10 to 9. Canonical event count aligned to 116 across all registries. |
| v2.10 | March 22, 2026 | LOCKED | SD decision execution — 7 ESR amendments. (1) PS-B3: satisfies_custody_gate field added to DEVICE_WRITE_OFF_CONFIRMED. (2) PS-B11: LIABILITY_AUTO_ADJUSTED internal event added to PS. (3) CCS-F02: previous_state field added to CL_DEACTIVATION_INITIATED. (4) ESR Amendment: exclusion_flags field added to EXIT_COMPLETED. (5) ONB-H1: is_permanent field added to CSP_REENTRY_DENIED. (6) CCS-F03: REMEDIATION_PLAN_SUBMITTED canonical event added under DAS. (7) CS-4.2: SETTLEMENT_CORRECTION_ISSUED canonical event added under CS. Canonical count 116 to 118. +1 internal (LIABILITY_AUTO_ADJUSTED). |
| v2.10.1 | March 23, 2026 | LOCKED | CLS Part D cross-artifact alignment. (D1/F9) PAUSE_DURATION_EXCEEDED reclassified from FACT to INTERNAL — self-consumed timer event, no external consumers. Replay notes updated. (D2/F10) CL_STATE_CHANGED replay notes corrected: was "FACT. Reconstruct connection state machine…", now "INTERNAL. Audit-trail only…" — aligns with event_class INTERNAL reclassification done in CLS-B1. CUSTODY_CONFIRMED consumer list already correct (PS, XS; CLS absent). No event additions/removals. Canonical count unchanged (118); internal count +1 (PAUSE_DURATION_EXCEEDED now internal, joining CL_STATE_CHANGED and LIABILITY_AUTO_ADJUSTED). |
| v2.11 | March 23, 2026 | LOCKED | Payment OS v1.8 amendment. +3 canonical events: WITHDRAWAL_INITIATED, WITHDRAWAL_COMPLETED, WITHDRAWAL_FAILED (all PS, FACT, csp-scoped). DEPOSIT_BALANCE_UPDATED entry_type enum extended +2 (SECURITY_PAID, SECURITY_FROM_WALLET — total 8 values). cross_ledger_ref conditional field added to DEPOSIT_BALANCE_UPDATED payload. PS events 2→5 canonical (+1 internal unchanged). Canonical count 117→120. Internal count unchanged (3). |
| v2.12 | March 23, 2026 | LOCKED | SETTLEMENT_CORRECTION_ISSUED payload amendment. +2 fields: correction_event_id (UUID — primary key and idempotency anchor), correction_intent (Enum: PAYABLE / RECOVERY_REQUIRED — CS economic intent, PS resolves execution outcome). corrected_at description clarified as metadata-only (not part of identity or dedup logic). No event additions/removals. Canonical count unchanged (120). |
| v2.13 | March 23, 2026 | LOCKED | GAP-36 payload expansion: all ~29 abbreviated event payloads expanded to full field-level tables. Zero single-line payload summaries remain. NS3/NS4 emitter labels updated. 119 canonical + 3 internal = 122 total. |
| v2.14 | March 23, 2026 | LOCKED | CCS Step 1 — NS5 registration + 2 new events. (1) +ZONE_SUPPLY_ACTION_REQUIRED (CCS, Fact, zone — supply action signal to NS5). (2) +ZONE_PIPELINE_STATUS (NS5, Fact, zone — pipeline feedback from strategy/ops). (3) §3.5a NS5 subsection added. CCS events 21→22. Canonical count 119→121. Internal unchanged (3). Total 122→124. |
| v2.15 | March 23, 2026 | LOCKED | EVALUATION_CYCLE_CLOSED QS enum extension. (1) overall_quality_state enum extended +3: RECOVERY, NOT_EVALUABLE_ZERO_BASE, INSUFFICIENT_DATA (aligns with Quality OS v1.10 composite states). (2) domain_results[].state enum extended +3: INSUFFICIENT_DATA, SUSPENDED, NOT_EVALUABLE_ZERO_BASE (aligns with Quality OS domain-level states for telemetry gaps, P18 suspension, and zero-base). (3) CS (Compensation Service) added as required consumer of EVALUATION_CYCLE_CLOSED — CS needs quality state for bonus review/pause/resume logic. No event additions/removals. Canonical count unchanged (121). |
| v2.16 | March 23, 2026 | LOCKED | ACS conformance amendments (Tasks 6/7/8). (1) Task 6: DEVICE_WRITE_OFF_CONFIRMED 6 payload fields changed from Integer (paise) to Integer (units) — OS INV-ACO-03 authority; ACS emits units, PS converts to paise at consumption time using Rate Card. (2) Task 7: CUSTODY_PATTERN_UPDATED consumer list updated to ES (req) + projection layer (non-required) — ES is required consumer per OS §6.3 and Enforcement OS dependency. (3) Task 8 (OI-ACS-03): CUSTODY_STATE_CHANGED previous_state/new_state enums changed ASSIGNED→CUSTODIED — aligned to ACS OS v1.5 §4.2 canonical state name. idle_days conditional references updated. CUSTODY_CARRY_FEE_ACCRUED idle_device_count description updated ASSIGNED→CUSTODIED. No event additions/removals. Canonical count unchanged (121). |
| v2.17 | March 23, 2026 | LOCKED | SR OS v1.2 downstream corrections. (AMD-SR-01) FIRST_RESPONSE_MISSED: consumers field added — QS only (advisory pattern signal); ES is NOT a consumer per INV-SR-18, enforcement receives via QS pattern detection only. (AMD-SR-03) COMPLAINT_TASK_CREATED: CL OS and D&A OS removed from consumers — neither OS has a defined v1 inbound contract; projection layer (non-required) only. No event additions/removals. Canonical count unchanged (121). |
| v2.18 | March 23, 2026 | LOCKED | CI OS v1.2 deregistrations and consumer correction. (1) CI_RESET_STARTED removed — CAPABILITY_RESET state eliminated in CI OS v1.2. (2) CI_INTERVENTION_EXTENDED removed — PROLONGED_INTERVENTION state eliminated in CI OS v1.2. (3) CI_TERMINATED_BY_EXIT consumers corrected: DAS removed, ES (req) and CS (req) added per CI OS v1.2 §7.2. (4) §3.12 OS ref updated v1.0→v1.2, event count 9→7, deregistration note added. Canonical count 121→119. |
| v2.19 | March 24, 2026 | LOCKED | ENFORCEMENT_POSTURE_UPDATED consumer fix. Consumers updated from "projection layer (non-required)" to "CS (required), DAS (required), projection layer (non-required)". Aligns ESR with RR v1.10 (row 33) and Scaffold v2.14 (S05 ES emitted). ESR-RA parity rule enforced — ESR must reflect actual contract truth. No event additions/removals. Canonical count unchanged (119). |
| v2.20 | March 27, 2026 | DRAFT | v2.1 execution-layer alignment. (1) Glue Schema ID added to all 122 events: 119 FACT/COMMAND/PROJECTION events registered as `wiom.{EVENT_NAME}.v1`; 3 INTERNAL events marked N/A per CEF v2.0 §7. (2) Glue integration note added to Section 1 base envelope: event_version = Glue schema version, passed as X-Schema-Version header. (3) 28 camelCase payload field names corrected to snake_case per CEF v2.0 §8 mandatory rule. No event names changed. No fields added or removed. No consumers changed. Canonical count unchanged (119+3=122). |

---

*Wiom Event Schema Registry v2.20 -- DRAFT -- March 27, 2026 -- Wiom Internal*
