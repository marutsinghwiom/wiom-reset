# WIOM Platform — Engineering System Scaffold v2.17

**Status:** DRAFT — pending Adit cross-review + Satyam sign-off
**Date:** March 27, 2026
**Supersedes:** v2.16 (March 23, 2026)
**Scope:** Full system scaffold — 13 services + 5 named surfaces
**Governed by:** Backend Architecture v2.1, RA v2.14 (119 canonical + 3 internal = 122 events, 13 services + 5 named surfaces), ESR v2.20 (119 canonical + 3 internal = 122 total), SPR v1.17 (203 parameters: P1-P196 + RC-01-RC-07), Routing Registry v1.11 (119 canonical + 3 internal = 122 routing entries), CEF v2.0
**Purpose:** Provide engineering teams with the complete technical scaffold to build all services in the WIOM platform.
**v2.17 Migration:** namastack-outbox replaces Spring Modulith. Permit.io + App Mesh added. Glue Schema Registry added. Per-service v2.1 execution config blocks added. No service inventory, event surfaces, parameter bindings, or state stores changed.

---

## Table of Contents

1. [Common Engineering Framework](#1-common-engineering-framework)
2. [Service Scaffolds](#2-service-scaffolds)
   - [S01 — Connection Lifecycle Service (CLS)](#s01--connection-lifecycle-service-cls)
   - [S02 — Recharge Validator (RV)](#s02--recharge-validator-rv)
   - [S03 — Demand & Allocation Service (DAS)](#s03--demand--allocation-service-das)
   - [S04 — Quality Service (QS)](#s04--quality-service-qs)
   - [S05 — Enforcement Service (ES)](#s05--enforcement-service-es)
   - [S06 — Compensation Service (CS)](#s06--compensation-service-cs)
   - [S07 — Payment Service (PS)](#s07--payment-service-ps)
   - [S08 — Exit Service (XS)](#s08--exit-service-xs)
   - [S09 — Asset Custody Service (ACS)](#s09--asset-custody-service-acs)
   - [S10 — Capability Intervention Service (CIS)](#s10--capability-intervention-service-cis)
   - [S11 — Support & Resolution Service (SRS)](#s11--support--resolution-service-srs)
   - [S12 — Capacity & Coverage Service (CCS)](#s12--capacity--coverage-service-ccs)
   - [S13 — Customer Access Entitlement Service (CAES)](#s13--customer-access-entitlement-service-caes)
   - [S14 — Onboarding Service (ONB)](#s14--onboarding-service-onb)
   - [NS1 — Recharge Validator Surface](#ns1--recharge-validator-surface)
   - [NS2 — Customer Recharge Validator Surface](#ns2--customer-recharge-validator-surface)
   - [NS3 — Telemetry Pipeline Surface](#ns3--telemetry-pipeline-surface)
   - [NS4 — Configuration & Parameter Propagation Surface](#ns4--configuration--parameter-propagation-surface)
3. [Cross-Service Dependency Matrix](#3-cross-service-dependency-matrix)
4. [Distributed Read Layer Rules](#4-distributed-read-layer-rules)

---

## 1. Common Engineering Framework

### 1.1 Canonical Package Structure

Every service follows this structure. No deviation without architecture amendment.

```
{service-name}/
├── src/main/java/io/wiom/{service}/
│   ├── api/                    # REST controllers (inbound HTTP endpoints)
│   │   ├── EventController.java      # Inbound routed events from other services
│   │   └── {Domain}Controller.java   # API Gateway endpoints (client-facing)
│   ├── domain/                 # Core business logic + state machine
│   │   ├── {Entity}.java             # JPA entities
│   │   ├── {Entity}Service.java      # Domain services (state transitions)
│   │   └── events/                   # Domain event records
│   │       └── {EventName}.java      # Java record implementing DomainEvent
│   ├── persistence/            # JPA repositories
│   │   └── {Entity}Repository.java
│   ├── projection/             # Read models (non-authoritative)
│   ├── routing/                # HttpRoutingPublisher (from shared lib)
│   ├── authorization/          # Permit.io integration (from shared lib)
│   ├── idempotency/            # Processed events dedup
│   │   └── ProcessedEventRepository.java
│   └── config/                 # Spring config
├── src/main/resources/
│   ├── application.yml
│   └── db/migration/           # Flyway SQL scripts
│       ├── V1__create_audit_function.sql
│       ├── V2__create_domain_tables.sql
│       ├── V3__create_audit_tables.sql
│       ├── V4__create_processed_events.sql
│       └── V5__create_indexes.sql
├── src/test/java/
│   ├── integration/            # @SpringBootTest with Testcontainers
│   ├── contract/               # Event schema validation tests
│   └── unit/                   # Domain logic unit tests
└── pom.xml
```

### 1.2 Shared Maven Dependencies

Every service includes:

```xml
<dependencies>
    <!-- Spring Boot -->
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-web</artifactId></dependency>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-jpa</artifactId></dependency>

    <!-- namastack-outbox (replaces Spring Modulith) -->
    <dependency><groupId>io.namastack</groupId><artifactId>namastack-outbox-spring-boot-starter</artifactId></dependency>

    <!-- Redis (routing registry) -->
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-redis</artifactId></dependency>

    <!-- Tracing -->
    <dependency><groupId>io.micrometer</groupId><artifactId>micrometer-tracing-bridge-otel</artifactId></dependency>

    <!-- Glue Schema Registry -->
    <dependency><groupId>software.amazon.glue</groupId><artifactId>schema-registry-serde</artifactId></dependency>

    <!-- WIOM shared auth -->
    <dependency><groupId>io.wiom</groupId><artifactId>wiom-service-auth</artifactId></dependency>

    <!-- WIOM shared event framework -->
    <dependency><groupId>io.wiom</groupId><artifactId>wiom-event-framework</artifactId></dependency>

    <!-- PostgreSQL -->
    <dependency><groupId>org.postgresql</groupId><artifactId>postgresql</artifactId><scope>runtime</scope></dependency>

    <!-- Flyway -->
    <dependency><groupId>org.flywaydb</groupId><artifactId>flyway-core</artifactId></dependency>

    <!-- Test -->
    <dependency><groupId>org.testcontainers</groupId><artifactId>postgresql</artifactId><scope>test</scope></dependency>
</dependencies>
```

### 1.3 namastack-outbox + Infrastructure Configuration (All Services)

```yaml
spring:
  application:
    name: {service-name}   # e.g., connection-svc
  datasource:
    url: jdbc:postgresql://${DB_HOST}:5432/${DB_NAME}
    username: ${DB_USER}
    password: ${DB_PASS}
  redis:
    host: ${REDIS_HOST}
    port: 6379

namastack:
  outbox:
    retry-policy: exponential
    max-retries: 5
    initial-delay: PT1S
    max-delay: PT300S
    multiplier: 2.0
    jitter: 0.1
    table-name: outbox_records
    polling-interval: PT5S

wiom:
  auth:
    pdp-url: http://localhost:7766    # Permit.io PDP sidecar
  glue:
    registry-name: wiom-event-schemas  # AWS Glue Schema Registry
    region: ${AWS_REGION}
```

**v2.1 Infrastructure per service (default configuration):**

| Component | Config | Notes |
|---|---|---|
| namastack-outbox | `outbox_records` table, exponential retry, PT5S polling | Replaces Spring Modulith event dispatch. outbox_records table created by namastack Flyway migration — do NOT create manually. |
| Permit.io PDP | Sidecar on localhost:7766 | mTLS identity from App Mesh → Permit.io policy decision. Replaces X-Source-Service header trust. |
| App Mesh / Envoy | Envoy sidecar per pod | mTLS for service-to-service identity. Injected by AWS App Mesh controller. |
| Glue Schema Registry | `wiom-event-schemas` registry | Pre-dispatch validation for FACT/COMMAND/PROJECTION events. INTERNAL events exempt. |
| Dedicated RDS | One PostgreSQL instance per service | Already true in v2.16 — now explicit. No shared databases. |
| Fivetran CDC | outbox_records + processed_events → Snowflake | Analytical audit trail. 1-5 min latency. Not operational. |

### 1.4 Idempotency Table (All Services — per CEF v2.0 §4.2)

```sql
-- V4__create_processed_events.sql
CREATE TABLE processed_events (
    event_id          UUID NOT NULL,
    partition_key     VARCHAR(255) NOT NULL,
    processing_status VARCHAR(20) NOT NULL DEFAULT 'PROCESSED',
    processed_at      TIMESTAMP NOT NULL DEFAULT NOW(),
    superseded_by     UUID,
    failure_context   JSONB,
    PRIMARY KEY (event_id, partition_key)
);
CREATE INDEX idx_processed_events_status ON processed_events (processing_status, processed_at);
CREATE INDEX idx_processed_events_partition ON processed_events (partition_key, processed_at);
```

**PK rationale (CEF v2.0 §4.2):** `(event_id, partition_key)` — not `event_id` alone. Dedup and ordering are per consumer-side partition_key. `partition_key` = entity_scope key (connection_id / csp_id / zone_id / netbox_id / event_id for system-scoped).

**CLS exception:** CLS uses `(event_id, connection_id)` per RA IC-01 — compatible because for CLS, `partition_key = connection_id`.

**Status values (CEF v2.0 §4.3):**

| Status | When written |
|---|---|
| PROCESSED | Event successfully processed |
| DUPLICATE | Same event_id + partition_key already exists — return 200, log `LOG_DUPLICATE_EVENT_DISCARDED` |
| SUPERSEDED | Lost precedence resolution (CEF §2) — include `superseded_by` = winning event_id |
| FAILED | Processing failed after retries or late-event rejected (CEF §1.3) — include `failure_context` JSONB |
| REPLAY_SKIPPED | Command event encountered during replay mode (CEF §3) |

### 1.5 Audit Log Table + Trigger Function (All Services — per CEF v2.0 §6.2)

Every service has a single `{service}_audit_log` table (not per-table audit tables). The trigger function inserts into this service-level table on every INSERT/UPDATE/DELETE, linking each audit row to the triggering event.

```sql
-- V1__create_audit_function.sql
-- V3__create_audit_tables.sql (per service: CREATE TABLE {service}_audit_log)

CREATE TABLE {service}_audit_log (
    audit_id           BIGSERIAL PRIMARY KEY,
    table_name         VARCHAR(100) NOT NULL,
    operation          VARCHAR(10) NOT NULL,  -- INSERT / UPDATE / DELETE
    old_row            JSONB,
    new_row            JSONB,
    changed_at         TIMESTAMP NOT NULL DEFAULT NOW(),
    trigger_event_id   UUID,
    trigger_event_type VARCHAR(100)
);

CREATE OR REPLACE FUNCTION audit_trigger_fn()
RETURNS TRIGGER AS $$
BEGIN
    INSERT INTO {service}_audit_log (table_name, operation, changed_at, old_row, new_row, trigger_event_id, trigger_event_type)
    VALUES (
        TG_TABLE_NAME,
        TG_OP,
        NOW(),
        CASE WHEN TG_OP IN ('UPDATE', 'DELETE') THEN to_jsonb(OLD) ELSE NULL END,
        CASE WHEN TG_OP IN ('INSERT', 'UPDATE') THEN to_jsonb(NEW) ELSE NULL END,
        current_setting('app.trigger_event_id', true)::UUID,
        current_setting('app.trigger_event_type', true)
    );
    RETURN COALESCE(NEW, OLD);
END;
$$ LANGUAGE plpgsql;
```

**Atomicity rule (CEF v2.0 §6.4):** Audit log write is part of the same `@Transactional` as the state mutation. Never async.

**Relationship-context rule (CEF v2.0 §6.3):** Services requiring explicit relationship context must add the owning entity's context at transition time:

| Service | Required context | Column to add to `{service}_audit_log` |
|---|---|---|
| CLS | `csp_id` | Connection's CSP can change via reassignment. Capture CSP at time of each transition. |
| PS | `csp_id` | Wallet owner context at time of mutation. |
| CS | `csp_id` | CSP at time of posture/settlement change. |
| SRS | `csp_id` | Assigned CSP at time of complaint transition. |
| DAS | `zone_id` | Zone context at time of allocation change. |

### 1.6 Event Envelope (All Events)

Every event Java record must include the full envelope per ESR §1 + CLAUDE.md v2.0 Rule 4:

```java
public interface DomainEvent {
    String getEventId();           // UUID string — unique per event
    String getEventType();         // Canonical name from EA-01, e.g., "SETTLEMENT_EXECUTION_COMPLETE"
    int getEventVersion();         // Schema version. Starts at 1. Matches Glue Schema Registry.
    String getEventClass();        // FACT | COMMAND | PROJECTION | INTERNAL
    Instant getEventTimestamp();    // Business timestamp — time of emission by source service
    String getSourceService();     // Kubernetes service name, e.g., "payment-svc"
    String getEntityScope();       // connection | csp | zone | asset | system
    String getEntityId();          // Primary entity ID. Absent when entity_scope = system.
    String getPartitionKey();      // Bus ordering key. = entity_id for non-system; = event_id for system scope.
    String getCorrelationId();     // From MDC via OutboxContextProvider. Null for standalone events (ESR-08).
    String getAggregateType();     // e.g., "Wallet", "Connection", "Complaint"
    String getActor();             // From MDC via OutboxContextProvider. "system" for system-triggered.
    String getCausationId();       // event_id of trigger event. Null for root events.
    Instant getOccurredAt();       // Business timestamp (same as eventTimestamp for v1 events)
}
```

**Envelope is mandatory.** Do not emit events with only business fields. All 14 fields must be populated. `correlationId`, `causationId`, and `occurredAt` may be null for root/standalone events per ESR-08. `aggregateType` and `actor` are always present.

### 1.7 Inbound Event Controller Pattern

```java
@RestController
@RequiredArgsConstructor
public class EventController {

    private final ProcessedEventRepository processedEvents;
    private final {Domain}Service domainService;

    @PostMapping("/{path}/event-name")
    public ResponseEntity<?> handleEvent(
            @RequestBody EventPayload payload,
            @RequestHeader("X-Correlation-Id") String corrId,
            @RequestHeader("X-Causation-Event-Id") String causeId,
            @RequestHeader("X-Source-Service") String sourceService) {

        // 1. Idempotency check
        if (processedEvents.exists(payload.eventId(), payload.entityId())) {
            log.info("DUPLICATE_EVENT_DISCARDED event_id={} entity_id={}", payload.eventId(), payload.entityId());
            return ResponseEntity.ok().build(); // Duplicate — logged per RA IC-04
        }

        // 2. Set MDC for downstream propagation
        MDC.put("traceId", corrId);
        MDC.put("causationEventId", causeId);
        MDC.put("actor", sourceService);

        // 3. Process — domain service handles state transition + event publication
        domainService.handle(payload);

        // 4. Record processed
        processedEvents.save(payload.eventId(), payload.entityId());

        return ResponseEntity.ok().build();
    }
}
```

### 1.8 Testing Strategy

| Test Type | Scope | Technology | Required |
|---|---|---|---|
| Unit | Domain logic, state transitions | JUnit 5, Mockito | Yes — all services |
| Integration | Full request → DB → event publication | @SpringBootTest + Testcontainers (PostgreSQL + Redis) | Yes — all services |
| Contract | Event schema validation against Glue | wiom-event-framework schema validator | Yes — all emitting services |
| Idempotency | Duplicate event handling | Integration test sending same event_id twice | Yes — all consuming services |
| Ordering | Out-of-order event handling | Integration test sending events with swapped timestamps | Yes — CLS, DAS |

---

## 2. Service Scaffolds

---

### S01 — Connection Lifecycle Service (CLS)

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `connection-svc` |
| Abbreviation | CLS |
| Governing OS | Connection Lifecycle OS v1.3 |
| State store | `ConnectionStateStore` — primary key: `connection_id` |
| Wave | 2 |
| State machine | 6 states: REQUESTED → PENDING_INSTALL → ACTIVE → PAUSED → PENDING_DEACTIVATION → DEACTIVATED |

**Events Emitted (9)**

| # | Event | Class | Entity Scope | Routing Targets |
|---|---|---|---|---|
| 1 | CL_CONNECTION_REQUESTED | Fact | connection | DAS (req), QS (req), projection layer (non-required) |
| 2 | CL_STATE_CHANGED | Internal | connection | CLS (self-consumed, audit trail). No external routing — downstream services consume specific typed events. |
| 3 | CL_CONNECTION_ACTIVATED | Fact | connection | CS (req), QS (req), CCS (req), CAES (req), projection layer (non-required) |
| 4 | CL_CONNECTION_PAUSED | Fact | connection | CCS (req), QS (req), CAES (req), projection layer (non-required) |
| 5 | CL_DEACTIVATION_INITIATED | Fact | connection | CS (req), ACS (req), DAS (req), CCS (req), projection layer (non-required) |
| 6 | CL_CONNECTION_DEACTIVATED | Fact | connection | DAS (req), CS (req), QS (req), projection layer (non-required) |
| 7 | CL_CSP_CHANGED | Fact | connection | CS (req), QS (req), projection layer (non-required) |
| 8 | PAUSE_DURATION_EXCEEDED | Internal | connection | CLS (self-consumed timer event). No external routing. |
| 9 | REQUEST_EXPIRED | Fact | connection | DAS (req), projection layer (non-required) |

Events 2, 8–9 are self-consumed within service boundary (no routing entry for self-dispatch). Events 2 and 8 are Internal class; remaining 7 are Fact.

**Events Consumed (6)**

| # | Event | Source | Endpoint | Required |
|---|---|---|---|---|
| 1 | ALLOCATION_ACCEPTED | allocation-svc | POST /connections/allocation-accepted | Yes |
| 2 | REASSIGNMENT_COMPLETE | allocation-svc | POST /connections/reassignment-complete | Yes |
| 3 | RECHARGE_EXPIRED | recharge-validator-svc | POST /connections/recharge-expired | Yes |
| 4 | RECHARGE_CONFIRMED | recharge-validator-svc | POST /connections/recharge-confirmed | Yes |
| 5 | SYSTEM_DEACTIVATION | exit-svc | POST /connections/system-deactivation | Yes |
| 6 | EXIT_TRIGGER_USER_STATE_CHANGE | exit-svc | POST /connections/exit-trigger-user-state-change | Yes |

**Event Payload Additions (v2.7)**

RECHARGE_CONFIRMED — additional fields:
```
detectionSource: String  // "CSP" or "TELEMETRY" — per BDN-CL-01
```

INSTALLATION_FAILED — additional fields:
```
failureSubreasonCode: String       // e.g., CSP_NO_SHOW, COVERAGE_NOT_FEASIBLE — per BDN-CL-02
failureSubreasonSource: String     // CUSTOMER | CSP | SYSTEM
failureSubreasonConfidence: String // HIGH | MEDIUM | LOW
```

REQUEST_EXPIRED — additional fields:
```
failureSubreasonCode: String       // e.g., CSP_NO_SHOW, COVERAGE_NOT_FEASIBLE — per BDN-CL-02
failureSubreasonSource: String     // CUSTOMER | CSP | SYSTEM
failureSubreasonConfidence: String // HIGH | MEDIUM | LOW
```

**Parameter Bindings**

| Parameter | Key | Binding |
|---|---|---|
| P74 | CL_T_INSTALL_WINDOW | Event-driven: at PENDING_INSTALL entry |
| P75 | CL_T_REQUEST_EXPIRY | Event-driven: at CONNECTION_REQUEST |
| P76 | CL_T_PAUSE_MAX_DURATION | Event-driven: at ACTIVE→PAUSED |
| P77 | CL_T_DEACTIVATION_TIMEOUT | Event-driven: at PENDING_DEACTIVATION |
| P78 | CL_N_INSTALL_RETRY_MAX | Event-driven: per INSTALLATION_FAILED |
| P79 | CL_T_ACTIVATION_CONFIRMATION_WINDOW | Event-driven: at INSTALLATION_COMPLETE |
| P80 | CL_N_PAUSE_MAX_EPISODES | Event-driven: per ACTIVE→PAUSED |
| P174 | CL_FAIL_MIN_SAMPLE | Batch: min failure count for sub-reason signals |

**Database Schema**

| Table | Type | Audit? | Notes |
|---|---|---|---|
| `connections` | Domain — state machine root | Yes (domain-specific: `connection_audit_log`) | 6-state lifecycle. Primary key: connection_id |
| `connection_audit_log` | Domain audit | No (IS the audit) | from_state, to_state, trigger_event_id, trigger_event_type, source_service |
| `processed_events` | Infrastructure | No | Idempotency: event_id + connection_id |

**Key Invariants**
- Write boundary: Only CLS transitions connection state. No other service may write connection lifecycle state.
- Idempotency: event_id + connection_id (IC-01)
- Precedence: SYSTEM_DEACTIVATION > USER_DEACTIVATION > RECHARGE events > ALLOCATION events > Timeouts (RA §7.2)
- Self-consumption: PAUSE_DURATION_EXCEEDED, REQUEST_EXPIRED within service boundary with processed_events dedup

---

### S02 — Recharge Validator (RV)

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `recharge-validator-svc` |
| Abbreviation | RV |
| Governing OS | CL OS v1.3 (named system surface) |
| State store | None — RV has no state store |
| Type | Named surface, not a service |

**Events Emitted (2)**

| # | Event | Class | Entity Scope | Routing Targets |
|---|---|---|---|---|
| 1 | RECHARGE_EXPIRED | Fact | connection | CLS (req) |
| 2 | RECHARGE_CONFIRMED | Fact | connection | CLS (req) |

**Events Consumed:** None (execution surface — receives from ISP/telco recharge gateway)

**Key Invariants**
- No state ownership. Emits events only.
- IC-06: Duplicate RECHARGE_EXPIRED for already-PAUSED connection discarded by CLS. Duplicate RECHARGE_CONFIRMED for already-ACTIVE connection discarded by CLS.

---

### S03 — Demand & Allocation Service (DAS)

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `allocation-svc` |
| Abbreviation | DAS |
| Governing OS | Demand & Allocation OS v1.4 |
| State store | `AllocationStateStore` — primary key: `connection_id` |
| Wave | 2 |

**Events Emitted (12)**

| # | Event | Class | Entity Scope | Key Routing Targets |
|---|---|---|---|---|
| 1 | ALLOCATION_ACCEPTED | Fact | connection | CLS (req) |
| 2 | REASSIGNMENT_COMPLETE | Fact | connection | CLS (req) |
| 3 | ~~OFFER_CREATED~~ | — | — | REMOVED — not a canonical cross-service event. DAS-internal only if needed for dashboard projections. |
| 4 | ALLOC_STATE_ROUTING_FAILURE | Fact | zone | XS (req), CCS (req), projection layer (non-required) |
| 5 | ALLOC_STATE_ZONE_SUPPLY | Fact | zone | XS, CCS (req), projection layer (non-required) |
| 6 | DECLINE_PATTERN | Fact | csp | QS (req), ES (req), projection layer (non-required) |
| 7 | LOW_CONVERSION_PATTERN_DETECTED | Fact | csp | ES (req), projection layer (non-required) |
| 8 | SINGLE_PROVIDER_CONTINUITY_ACTIVE | Fact | zone | CCS (req), projection layer (non-required) |
| 9 | ZONE_SUPPLY_DEFICIT_SIGNAL | Fact | zone | CCS (req), projection layer (non-required) |
| 10 | P46_BREACH_BY_CONTINUITY | Fact | zone | CCS (req), projection layer (non-required) |
| 11 | EMERGENCY_OVERRIDE_ACTIVATED | Fact | zone | projection layer (non-required) |
| 12 | EMERGENCY_OVERRIDE_EXPIRED | Fact | zone | projection layer (non-required) |
| 13 | REMEDIATION_PLAN_SUBMITTED | Fact | zone | CCS (req), projection layer (non-required) |

**Events Consumed (26 — heaviest consumer)**

| # | Event | Source | Endpoint |
|---|---|---|---|
| 1 | CL_CONNECTION_REQUESTED | connection-svc | POST /allocations/connection-requested |
| 2 | CL_DEACTIVATION_INITIATED | connection-svc | POST /allocations/deactivation-initiated |
| 3 | CL_CONNECTION_DEACTIVATED | connection-svc | POST /allocations/connection-deactivated |
| 4 | REQUEST_EXPIRED | connection-svc | POST /allocations/request-expired |
| 5 | QUAL_STATE_AT_RISK | quality-svc | POST /allocations/quality-at-risk |
| 6 | QUAL_STATE_NON_COMPLIANT | quality-svc | POST /allocations/quality-non-compliant |
| 7 | ENFORCEMENT_POSTURE_UPDATED | enforcement-svc | POST /allocations/enforcement-posture-updated |
| 8 | CI_ROUTING_TAPER_ACTIVE | intervention-svc | POST /allocations/ci-routing-taper-active |
| 9 | CI_ROUTING_TAPER_LIFTED | intervention-svc | POST /allocations/ci-routing-taper-lifted |
| 10 | ZONE_SUPPLY_PRESSURE | capacity-svc | POST /allocations/zone-supply-pressure |
| 11 | ZONE_REDUNDANCY_PRESSURE | capacity-svc | POST /allocations/zone-redundancy-pressure |
| 12 | ZONE_REDUNDANCY_CRITICAL | capacity-svc | POST /allocations/zone-redundancy-critical |
| 13 | CSP_ZONE_ELIGIBILITY | capacity-svc | POST /allocations/csp-zone-eligibility |
| 14 | ZONE_DEFINITION | capacity-svc | POST /allocations/zone-definition |
| 15 | ZONE_CLASSIFICATION | capacity-svc | POST /allocations/zone-classification |
| 16 | EXIT_ABORTED | exit-svc | POST /allocations/exit-aborted |
| 17 | REALLOCATION_TIMEOUT_REACHED | exit-svc | POST /allocations/reallocation-timeout-reached |
| 18 | EXIT_INITIATED | exit-svc | POST /allocations/exit-initiated |
| 19 | EXIT_STAGE_CHANGED | exit-svc | POST /allocations/exit-stage-changed |
| 20 | EXIT_COMPLETED | exit-svc | POST /allocations/exit-completed |
| 21 | ZONE_INACTIVE_DECLARED | capacity-svc | POST /allocations/zone-inactive-declared |
| 22 | ZONE_INACTIVE_REVERSED | capacity-svc | POST /allocations/zone-inactive-reversed |
| 23 | CAPACITY_BREACH_CRITICAL | capacity-svc | POST /allocations/capacity-breach-critical |
| 24 | CROSS_ZONE_DIRECTIVE | capacity-svc | POST /allocations/cross-zone-directive |
| 25 | ELIGIBILITY_INCONSISTENCY | capacity-svc | POST /allocations/eligibility-inconsistency |
| 26 | CAPACITY_CAP_UPDATED | capacity-svc | POST /allocations/capacity-cap-updated |

**Parameter Bindings**

| Parameter | Key | Binding |
|---|---|---|
| P40 | DAO_T_UNASSIGNED_MAX | Event-driven |
| P41 | DAO_T_ACCEPTANCE_WINDOW | Event-driven |
| P42–P45 | Eligibility cycles/ramp | Batch: cycle boundary |
| P46 | DAO_N_MAX_ACTIVE_CONNECTIONS | Batch: per-zone |
| ~~P47–P48~~ | ~~Routing score weights~~ | Retired — DAS uses hierarchical ranking, not weighted scoring (per D&A OS v1.4) |
| P49–P51 | Reallocation grace/retry/cooldown | Event-driven |
| P52 | DAO_N_MIN_ELIGIBLE_CSPS | Batch: Tier 1 |
| P53–P54 | Baseline exposure/acceptance action | Batch/Event |
| P138–P143 | BDN: sample/conversion/continuity/realloc/override | Batch/Event |
| P141 | P_DA_REALLOC_BATCH_PER_CSP | Batch: per-CSP reallocation batch size |
| P142 | P_DA_REALLOC_BATCH_PER_ZONE | Batch: per-zone reallocation batch size |
| P187 | DA_REALLOC_STARVATION_CYCLES | Batch: starvation cycle threshold for reallocation (SPR §13c) |
| P191 | DAS_HELD_ALLOCATION_SWEEP_INTERVAL | Event-driven: held allocation sweep interval |
| P193 | DAO_M_REALLOCATION_BATCH_PCT | Batch: reallocation batch percentage |
| P194 | DAO_M_ZONE_CONCENTRATION_ALERT | Batch: zone concentration alert threshold |
| P195 | DAO_N_MAX_SAME_CONNECTION_REASSIGN | Event-driven: max same-connection reassignment count |
| P196 | DAO_N_SUSTAINED_CONCENTRATION_CYCLES | Batch: sustained concentration cycle threshold |

**Database Schema**

| Table | Type | Audit? |
|---|---|---|
| `allocations` | Domain — state per connection | Yes |
| `allocation_audit_log` | Service audit (CEF §6.2) | No (IS the audit). Includes `zone_id` per CEF §6.3 relationship-context rule. |
| `csp_zone_exposure` | Derived — routing context | No (rebuildable) |
| `active_connection_counts` | Derived — counter | No (rebuildable from CL_* events per RM-02a) |
| `processed_events` | Infrastructure (CEF §4.2) | No |

---

### S04 — Quality Service (QS)

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `quality-svc` |
| Abbreviation | QS |
| Governing OS | Quality OS v1.10 |
| State store | `SLAStateStore` — primary key: `csp_id` |
| Wave | 1 |

**Events Emitted (8)**

| # | Event | Class | Routing Targets |
|---|---|---|---|
| 1 | EVALUATION_CYCLE_CLOSED | Fact | ES (req), CS (req), projection layer (non-required) |
| 2 | QUAL_STATE_AT_RISK | Fact | ES (req), DAS (req), XS, CIS (req), projection layer (non-required) |
| 3 | QUAL_STATE_NON_COMPLIANT | Fact | ES (req), DAS (req), CCS, CIS (req), projection layer (non-required) |
| 4 | QUAL_STATE_COMPLIANT | Fact | ES (req), CIS (req), projection layer (non-required) |
| 5 | TELEMETRY_RELIABILITY_BREACH | Fact | ES (req), projection layer (non-required) |
| 6 | COMPLAINT_VOLUME_ANOMALY_FLAG | Fact | projection layer (non-required) only |
| 7 | CUSTOMER_RATING_SUBMITTED | Fact | projection layer (non-required) (self-consumed within service boundary) |
| 8 | QUAL_STATE_RECOVERY | Fact | ES (req), projection layer (non-required) |

**Events Consumed (12)**

| # | Event | Source | Endpoint |
|---|---|---|---|
| 1 | CL_CONNECTION_REQUESTED | connection-svc | POST /quality/connection-requested |
| 2 | CL_CONNECTION_ACTIVATED | connection-svc | POST /quality/connection-activated |
| 3 | CL_CONNECTION_PAUSED | connection-svc | POST /quality/connection-paused |
| 4 | CL_CONNECTION_DEACTIVATED | connection-svc | POST /quality/connection-deactivated |
| 5 | CL_CSP_CHANGED | connection-svc | POST /quality/csp-changed |
| 6 | COMPLAINT_RESOLUTION_SIGNAL | resolution-svc | POST /quality/complaint-resolution-signal |
| 7 | DECLINE_PATTERN | allocation-svc | POST /quality/decline-pattern |
| 8 | SRS_HEALTHY_WINDOW_CONFIRMED | resolution-svc | POST /quality/srs-healthy-window-confirmed |
| 9 | COMPLAINT_RECLASSIFIED_TO_PLATFORM | resolution-svc | POST /quality/complaint-reclassified-to-platform |
| 10 | FIRST_RESPONSE_MISSED | resolution-svc | POST /quality/first-response-missed |
| 11 | TELEMETRY_SNAPSHOT_AVAILABLE | telemetry-pipeline-svc | POST /quality/telemetry-snapshot-available |
| 12 | CUSTOMER_RATING_SUBMITTED | quality-svc (self) | self-consumed within service boundary |

**Parameter Bindings:** P01–P05, P17–P18, P122–P131

**Database Schema**

| Table | Type | Audit? |
|---|---|---|
| `sla_states` | Domain — per-CSP quality state | Yes (domain-specific: `sla_assessment_history`) |
| `sla_assessment_history` | Domain audit | No (IS the audit) |
| `complaint_resolution_data` | Domain — per-connection complaint resolution tracking | No |
| `customer_rating_data` | Domain — per-connection customer rating data | No |
| `connection_tracking` | Domain — per-connection lifecycle state tracking | No |
| `processed_events` | Infrastructure | No |

---

### S05 — Enforcement Service (ES)

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `enforcement-svc` |
| Abbreviation | ES |
| Governing OS | Enforcement OS v1.6 |
| State store | `EnforcementStateStore` — primary key: `csp_id` |
| Wave | 1 |

**Events Emitted (4)**

| # | Event | Class | Routing Targets |
|---|---|---|---|
| 1 | ENFORCEMENT_POSTURE_UPDATED | Fact | CS (req), DAS (req), projection layer (non-required) |
| 2 | CAPABILITY_RESET_TRIGGERED | Fact | CIS (req), projection layer (non-required) |
| 3 | ES_HEALTHY_CYCLE_CONFIRMED | Fact | CS (req), projection layer (non-required) |
| 4 | RESET_CLEARED | Fact | projection layer (non-required) |

**Events Consumed (12)**

| # | Event | Source | Endpoint |
|---|---|---|---|
| 1 | EVALUATION_CYCLE_CLOSED | quality-svc | POST /enforcement/evaluation-cycle-closed |
| 2 | QUAL_STATE_AT_RISK | quality-svc | POST /enforcement/quality-at-risk |
| 3 | QUAL_STATE_NON_COMPLIANT | quality-svc | POST /enforcement/quality-non-compliant |
| 4 | QUAL_STATE_COMPLIANT | quality-svc | POST /enforcement/quality-compliant |
| 5 | QUAL_STATE_RECOVERY | quality-svc | POST /enforcement/qual-state-recovery |
| 6 | CI_RECOVERY_CONFIRMED | intervention-svc | POST /enforcement/ci-recovery-confirmed |
| 7 | CI_TERMINATED_BY_EXIT | intervention-svc | POST /enforcement/ci-terminated-by-exit |
| 8 | TELEMETRY_RELIABILITY_BREACH | quality-svc | POST /enforcement/telemetry-reliability-breach |
| 9 | LOW_CONVERSION_PATTERN_DETECTED | allocation-svc | POST /enforcement/low-conversion-pattern-detected |
| 10 | DECLINE_PATTERN | allocation-svc | POST /enforcement/decline-pattern |
| 11 | DEVICE_WRITE_OFF_CONFIRMED | custody-svc | POST /enforcement/device-write-off-confirmed |
| 12 | CUSTODY_PATTERN_UPDATED | custody-svc | POST /enforcement/custody-pattern-updated |

**Parameter Bindings:** P06–P08, P15 (Constitutional), P110 (ES_EVALUATION_CYCLE_CLOSURE_TIMEOUT), P162–P163

**Database Schema**

| Table | Type | Audit? |
|---|---|---|
| `enforcement_postures` | Domain — per-CSP posture | Yes |
| `enforcement_tracks` | Domain — pattern tracking | Yes |
| `processed_events` | Infrastructure | No |

**Key Invariants**
- WA-03: ES acts on connection state indirectly via XS (B2 path). ES never emits SYSTEM_DEACTIVATION directly.
- CIS-ESR-01: ES consumes CI_RECOVERY_CONFIRMED and emits RESET_CLEARED. CIS does not emit RESET_CLEARED.

---

### S06 — Compensation Service (CS)

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `compensation-svc` |
| Abbreviation | CS |
| Governing OS | Compensation OS v1.9 |
| State store | `CompensationStateStore` — primary key: `csp_id` |
| Wave | 2 |

**Events Emitted (7)**

| # | Event | Class | Routing Targets |
|---|---|---|---|
| 1 | COMP_ENTITLEMENT_UPDATED | Fact | projection layer (non-required) |
| 2 | COMP_SETTLEMENT_STATUS_UPDATED | Fact | projection layer (non-required) |
| 3 | COMP_CONNECTION_CREDIT_ISSUED | Fact | projection layer (non-required) |
| 4 | COMP_INTERVENTION_SUPPORT_CREATED | Fact | PS (req), projection layer (non-required) |
| 5 | SETTLEMENT_LOCKED | Fact | PS (req), projection layer (non-required) |
| 6 | COMP_POSTURE_CHANGED | Fact | PS (req), projection layer (non-required) |
| 7 | SETTLEMENT_CORRECTION_ISSUED | Fact | PS (req), projection layer (non-required) |

**Events Consumed (16)**

| # | Event | Source | Endpoint |
|---|---|---|---|
| 1 | CL_CONNECTION_ACTIVATED | connection-svc | POST /compensation/connection-activated |
| 2 | CL_DEACTIVATION_INITIATED | connection-svc | POST /compensation/deactivation-initiated |
| 3 | CL_CONNECTION_DEACTIVATED | connection-svc | POST /compensation/connection-deactivated |
| 4 | CL_CSP_CHANGED | connection-svc | POST /compensation/csp-changed |
| 5 | EVALUATION_CYCLE_CLOSED | quality-svc | POST /compensation/evaluation-cycle-closed |
| 6 | ENFORCEMENT_POSTURE_UPDATED | enforcement-svc | POST /compensation/enforcement-posture-updated |
| 7 | CI_SUPPORT_DISBURSEMENT_APPROVED | intervention-svc | POST /compensation/ci-support-disbursement-approved |
| 8 | CI_TERMINATED_BY_EXIT | intervention-svc | POST /compensation/ci-terminated-by-exit |
| 9 | CUSTODY_CARRY_FEE_ACCRUED | custody-svc | POST /compensation/custody-carry-fee-accrued |
| 10 | EXIT_TRIGGER_UPSIDE_PAUSE | exit-svc | POST /compensation/exit-trigger-upside-pause |
| 11 | EXIT_TRIGGER_SETTLEMENT | exit-svc | POST /compensation/exit-trigger-settlement |
| 12 | ES_HEALTHY_CYCLE_CONFIRMED | enforcement-svc | POST /compensation/es-healthy-cycle-confirmed |
| 13 | EXIT_INITIATED | exit-svc | POST /compensation/exit-initiated |
| 14 | EXIT_STAGE_CHANGED | exit-svc | POST /compensation/exit-stage-changed |
| 15 | EXIT_COMPLETED | exit-svc | POST /compensation/exit-completed |
| 16 | SETTLEMENT_EXECUTION_COMPLETE | payment-svc | POST /compensation/settlement-execution-complete |

**Parameter Bindings:** P09–P14, P16, P16b–P16c, P111, RC-01–RC-07

**Database Schema**

| Table | Type | Audit? |
|---|---|---|
| `entitlements` | Domain — per-CSP per-cycle | Yes |
| `settlement_records` | Domain — settlement state | Yes |
| `credits` | Domain — append-only ledger | No (append-only) |
| `processed_events` | Infrastructure | No |

---

### S07 — Payment Service (PS)

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `payment-svc` |
| Abbreviation | PS |
| Governing OS | Payment OS v1.8 |
| State store | `PaymentStateStore` — primary key: `obligation_id` |
| Wave | 1 |

**Events Emitted (7)**

| # | Event | Class | Routing Targets |
|---|---|---|---|
| 1 | DEPOSIT_BALANCE_UPDATED | Fact | projection layer (non-required) |
| 2 | SETTLEMENT_EXECUTION_COMPLETE | Fact | XS (req), CS (req), projection layer (non-required) |
| 3 | WITHDRAWAL_INITIATED | Fact | projection layer (non-required) |
| 4 | WITHDRAWAL_COMPLETED | Fact | projection layer (non-required), Notification Service (non-required) |
| 5 | WITHDRAWAL_FAILED | Fact | projection layer (non-required), Notification Service (non-required) |
| 6 | ASSET_LIABILITY_SETTLED | Fact | projection layer (non-required) |
| 7 | LIABILITY_AUTO_ADJUSTED | Internal | csp | PS (audit only — no external routing) |

**Events Consumed (10)**

| # | Event | Source | Endpoint |
|---|---|---|---|
| 1 | COMP_INTERVENTION_SUPPORT_CREATED | compensation-svc | POST /payment/intervention-support-created |
| 2 | SETTLEMENT_LOCKED | compensation-svc | POST /payment/settlement-locked |
| 3 | EXIT_TRIGGER_SETTLEMENT | exit-svc | POST /payment/exit-trigger-settlement |
| 4 | DEVICE_WRITE_OFF_CONFIRMED | custody-svc | POST /payment/device-write-off-confirmed |
| 5 | COMP_POSTURE_CHANGED | compensation-svc | POST /payment/comp-posture-changed |
| 6 | CUSTODY_CARRY_FEE_ACCRUED | custody-svc | POST /payment/custody-carry-fee |
| 7 | CUSTODY_STATE_CHANGED | custody-svc | POST /payment/custody-state-changed |
| 8 | CUSTODY_CONDITION_CLASSIFIED | custody-svc | POST /payment/custody-condition-classified |
| 9 | SETTLEMENT_CORRECTION_ISSUED | compensation-svc | POST /payment/settlement-correction-issued |
| 10 | CUSTODY_CONFIRMED | custody-svc | POST /payment/custody-confirmed |

**Parameter Bindings:** P158 (PA_SETTLEMENT_RESERVE_MODE), P175 (PA_WITHDRAWAL_DAYS), P176 (PA_MAX_WITHDRAWALS_PER_DAY), P192 (PA_WITHDRAWAL_TIMEOUT)

**Database Schema**

| Table | Type | Audit? |
|---|---|---|
| `wallet_states` | Domain — wallet balance + settlement state | Yes |
| `deposit_ledger` | Domain — append-only | No (append-only — inherently auditable) |
| `settlement_records` | Domain — settlement lifecycle | Yes |
| `withdrawal_records` | Domain — withdrawal lifecycle | Yes |
| `withdrawal_executions` | Domain — withdrawal execution tracking | Yes |
| `csp_bank_accounts` | Domain — bank account registration | Yes |
| `payment_audit_log` | Service audit (CEF §6.2) | No (IS the audit). Includes `csp_id` per CEF §6.3 relationship-context rule. |
| `processed_events` | Infrastructure (CEF §4.2) | No |

---

### S08 — Exit Service (XS)

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `exit-svc` |
| Abbreviation | XS |
| Governing OS | Exit OS v1.7 |
| State store | `ExitStateStore` — primary key: `csp_id` |
| State machine | S0→S1→S2→S3→S4→S5→S6 + B-paths |
| Wave | 2 |

**Events Emitted (9)**

| # | Event | Class | Key Routing Targets |
|---|---|---|---|
| 1 | SYSTEM_DEACTIVATION | Command | CLS (req) |
| 2 | EXIT_TRIGGER_USER_STATE_CHANGE | Command | CLS (req), projection layer (non-required) |
| 3 | EXIT_TRIGGER_UPSIDE_PAUSE | Command | CS (req) |
| 4 | EXIT_TRIGGER_SETTLEMENT | Command | CS (req), PS (req) |
| 5 | EXIT_ABORTED | Fact | DAS (req), CCS (req), projection layer (non-required) |
| 6 | REALLOCATION_TIMEOUT_REACHED | Fact | DAS (req), projection layer (non-required) |
| 7 | EXIT_INITIATED | Fact | DAS (req), CS (req), ACS (req), CCS (req), CIS (req), projection layer (non-required) |
| 8 | EXIT_STAGE_CHANGED | Fact | CS (req), DAS (req), ACS (req), projection layer (non-required) |
| 9 | EXIT_COMPLETED | Fact | DAS (req), CS (req), ACS (req), CCS (req), ONB, projection layer (non-required) |

**Events Consumed (10)**

| # | Event | Source | Endpoint |
|---|---|---|---|
| 1 | ALLOC_STATE_ROUTING_FAILURE | allocation-svc | POST /exit/routing-failure |
| 2 | ALLOC_STATE_ZONE_SUPPLY | allocation-svc | POST /exit/zone-supply |
| 3 | QUAL_STATE_AT_RISK | quality-svc | POST /exit/quality-at-risk |
| 4 | CI_EXIT_RECOMMENDED | intervention-svc | POST /exit/ci-exit-recommended |
| 5 | CI_TERMINATED_BY_EXIT | intervention-svc | POST /exit/ci-terminated-by-exit |
| 6 | DEVICE_WRITE_OFF_CONFIRMED | custody-svc | POST /exit/device-write-off-confirmed |
| 7 | COVERAGE_STATE_ALTERNATE_AVAILABLE | capacity-svc | POST /exit/coverage-state-alternate-available |
| 8 | ZONE_VIABILITY | capacity-svc | POST /exit/zone-viability |
| 9 | ZONE_DEFINITION | capacity-svc | POST /exit/zone-definition |
| 10 | SETTLEMENT_EXECUTION_COMPLETE | payment-svc | POST /exit/settlement-execution-complete |

**Parameter Bindings:** P23–P39, P132–P134, P135 (external read — Capacity OS owned), P170–P172

**Database Schema**

| Table | Type | Audit? |
|---|---|---|
| `exit_states` | Domain — S0–S6 state machine | Yes |
| `exit_connections` | Domain — per-connection exit tracking | No (tracked by parent + events) |
| `processed_events` | Infrastructure | No |

---

### S09 — Asset Custody Service (ACS)

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `custody-svc` |
| Abbreviation | ACS |
| Governing OS | Asset Custody OS v1.5 |
| State store | `AssetCustodyStateStore` — primary key: `netbox_id` |
| Wave | 1 |

**Events Emitted (12)**

| # | Event | Class | Key Routing Targets |
|---|---|---|---|
| 1 | CUSTODY_STATE_CHANGED | Fact | PS (req), projection layer (non-required) |
| 2 | CUSTODY_CARRY_FEE_ACCRUED | Fact | CS (req), PS (req), projection layer (non-required) |
| 3 | CUSTODY_CONDITION_CLASSIFIED | Fact | PS (req), projection layer (non-required) |
| 4 | CUSTODY_CONFIRMED | Fact | PS (req), projection layer (non-required) |
| 5 | CUSTODY_PATTERN_UPDATED | Fact | ES (req), projection layer (non-required) |
| 6 | DEVICE_ORDER_REQUESTED | Fact | projection layer (non-required) |
| 7 | DEVICE_ORDER_APPROVED | Fact | projection layer (non-required) |
| 8 | DEVICE_ORDER_REJECTED | Fact | projection layer (non-required) |
| 9 | DEVICE_ORDER_DISPATCHED | Fact | projection layer (non-required) |
| 10 | DEVICE_ORDER_TIMEOUT | Fact | projection layer (non-required) |
| 11 | DEVICE_WRITE_OFF_TRIGGERED | Fact | projection layer (non-required) |
| 12 | DEVICE_WRITE_OFF_CONFIRMED | Fact | XS (req), PS (req), ES, projection layer (non-required) |

**Events Consumed (4)**

| # | Event | Source | Endpoint |
|---|---|---|---|
| 1 | CL_DEACTIVATION_INITIATED | connection-svc | POST /custody/deactivation-initiated |
| 2 | EXIT_INITIATED | exit-svc | POST /custody/exit-initiated |
| 3 | EXIT_STAGE_CHANGED | exit-svc | POST /custody/exit-stage-changed |
| 4 | EXIT_COMPLETED | exit-svc | POST /custody/exit-completed |

**Parameter Bindings:** P19–P22, P113 (dispatch confirmation), P159–P161 (write-off)

**Database Schema**

| Table | Type | Audit? |
|---|---|---|
| `device_custody` | Domain — per-netbox state | Yes |
| `custody_patterns` | Domain — pattern state | Yes |
| `carry_fee_accruals` | Domain — append-only | No (append-only) |
| `processed_events` | Infrastructure | No |

---

### S10 — Capability Intervention Service (CIS)

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `intervention-svc` |
| Abbreviation | CIS |
| Governing OS | CI OS v1.3 |
| State store | Intervention records — primary key: `intervention_id` |
| Wave | 2 |

**Events Emitted (7)**

| # | Event | Class | Key Routing Targets |
|---|---|---|---|
| 1 | CI_INTERVENTION_PLAN_ASSIGNED | Fact | projection layer (non-required) |
| 2 | CI_ROUTING_TAPER_ACTIVE | Fact | DAS (req), projection layer (non-required) |
| 3 | CI_ROUTING_TAPER_LIFTED | Fact | DAS (req), projection layer (non-required) |
| 4 | CI_SUPPORT_DISBURSEMENT_APPROVED | Fact | CS (req) |
| 5 | CI_RECOVERY_CONFIRMED | Fact | ES (req), projection layer (non-required) |
| 6 | CI_EXIT_RECOMMENDED | Fact | XS (req), projection layer (non-required) |
| 7 | CI_TERMINATED_BY_EXIT | Fact | XS (req), ES (req), CS (req), projection layer (non-required) |

**Events Consumed (5)**

| # | Event | Source | Endpoint |
|---|---|---|---|
| 1 | CAPABILITY_RESET_TRIGGERED | enforcement-svc | POST /intervention/capability-reset-triggered |
| 2 | QUAL_STATE_COMPLIANT | quality-svc | POST /intervention/qual-state-compliant |
| 3 | QUAL_STATE_AT_RISK | quality-svc | POST /intervention/qual-state-at-risk |
| 4 | QUAL_STATE_NON_COMPLIANT | quality-svc | POST /intervention/qual-state-non-compliant |
| 5 | EXIT_INITIATED | exit-svc | POST /intervention/exit-initiated |

**Parameter Bindings:** P101–P106, P108–P109 (P107 RETIRED — CI OS v1.3 eliminated PROLONGED_INTERVENTION state), P136–P137 (relapse), P188 (CI_MAX_INTERVENTION_DURATION_CYCLES), P189 (CI_AT_RISK_PERSISTENCE_THRESHOLD)

**Database Schema**

| Table | Type | Audit? |
|---|---|---|
| `intervention_records` | Domain — intervention lifecycle | Yes |
| `processed_events` | Infrastructure | No |

---

### S11 — Support & Resolution Service (SRS)

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `resolution-svc` |
| Abbreviation | SRS |
| Governing OS | Support & Resolution OS v1.2 |
| State store | Complaint records — primary key: `complaint_id` |
| State machine | INTAKE → CLASSIFIED → ASSIGNED → (ESCALATED) → RESOLVED → CLOSED / UNRESOLVABLE |
| Wave | 2 |

**Events Emitted (11)**

| # | Event | Class | Key Routing Targets |
|---|---|---|---|
| 1 | COMPLAINT_RECEIVED | Fact | projection layer (non-required) |
| 2 | COMPLAINT_CLASSIFIED | Fact | projection layer (non-required) |
| 3 | COMPLAINT_TASK_CREATED | Fact | projection layer (non-required) |
| 4 | COMPLAINT_ESCALATED | Fact | projection layer (non-required) |
| 5 | COMPLAINT_RESOLVED | Fact | projection layer (non-required) |
| 6 | COMPLAINT_RESOLUTION_SIGNAL | Fact | QS (req), projection layer (non-required) |
| 7 | SRS_HEALTHY_WINDOW_CONFIRMED | Fact | QS (req) |
| 8 | COMPLAINT_RECLASSIFIED_TO_PLATFORM | Fact | QS (req), projection layer (non-required) |
| 9 | FIRST_RESPONSE_MISSED | Fact | QS (req — advisory pattern signal per INV-SR-18) |
| 10 | TASK_AUTO_REASSIGNED | Fact | projection layer (non-required) |
| 11 | PLATFORM_TAKEOVER_INITIATED | Fact | projection layer (non-required) |

**Event Payload Additions (v2.7)**

COMPLAINT_RESOLUTION_SIGNAL — additional fields:
```
lineage_id: String    // root complaint_id if reopened — per BDN-SR-04
is_reopen: Boolean    // true if reopened within P_SR_REOPEN_WINDOW
reopen_count: Integer // number of reopens in this lineage
```

**Events Consumed (1)**

| # | Event | Source | Endpoint |
|---|---|---|---|
| 1 | CAEO_ACCESS_STATE_CHANGED | access-entitlement-svc | POST /resolution/access-state-changed |

**Parameter Bindings:** P89–P100, P153–P157, P173, P155 (P_SR_REOPEN_WINDOW), P173 (P_SR_MAX_HANDOFF_COUNT)

**Key Invariants**
- SRS-ESR-01: Enforcement OS must NOT subscribe to any SRS event directly. Only path: SRS → QS → ES.
- Entity partitioning: partition_key = connection_id (not complaint_id). All SRS events ordered per connection.

**Database Schema**

| Table | Type | Audit? |
|---|---|---|
| `complaints` | Domain — complaint lifecycle | Yes |
| `tasks` | Domain — task assignment | Yes |
| `escalations` | Domain — escalation tier history | Yes |
| `processed_events` | Infrastructure | No |

---

### S12 — Capacity & Coverage Service (CCS)

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `capacity-svc` |
| Abbreviation | CCS |
| Governing OS | Capacity & Coverage OS v1.4 |
| State store | `CapacityStateStore` — primary key: `zone_id + csp_id` |
| Wave | 2 |

**Events Emitted (22)**

| # | Event | Class | Key Routing Targets |
|---|---|---|---|
| 1 | ZONE_SUPPLY_PRESSURE | Projection | DAS, projection layer (non-required) |
| 2 | ZONE_REDUNDANCY_PRESSURE | Projection | DAS, projection layer (non-required) |
| 3 | ZONE_REDUNDANCY_CRITICAL | Fact | DAS (req), projection layer (non-required) |
| 4 | CSP_ZONE_ELIGIBILITY | Fact | DAS (req), projection layer (non-required) |
| 5 | ZONE_DEFINITION | Fact | DAS (req), XS, projection layer (non-required) |
| 6 | ZONE_CLASSIFICATION | Fact | DAS (req), projection layer (non-required) |
| 7 | COVERAGE_STATE_ALTERNATE_AVAILABLE | Fact | XS (req), projection layer (non-required) |
| 8 | ZONE_INACTIVE_DECLARED | Fact | DAS (req), projection layer (non-required) |
| 9 | ZONE_INACTIVE_REVERSED | Fact | DAS (req), projection layer (non-required) |
| 10 | CAPACITY_BREACH_CRITICAL | Fact | DAS (req), projection layer (non-required) |
| 11 | ZONE_CAPACITY_DEFICIT_CONFIRMED | Fact | projection layer (non-required) |
| 12 | ZONE_SUPPLY_RECOVERY_DETECTED | Fact | projection layer (non-required) |
| 13 | COVERAGE_SHRUNK | Fact | projection layer (non-required) |
| 14 | COVERAGE_RESTORED | Fact | projection layer (non-required) |
| 15 | ZONE_SUPPLY_DEFICIT_PERSISTING | Fact | projection layer (non-required) |
| 16 | CROSS_ZONE_DIRECTIVE | Fact | DAS (req), projection layer (non-required) |
| 17 | ZONE_VIABILITY | Fact | XS, projection layer (non-required) |
| 18 | ZONE_CAPACITY_SATURATION | Fact | projection layer (non-required) |
| 19 | STRUCTURAL_NON_COMPLIANCE | Fact | projection layer (non-required) |
| 20 | ELIGIBILITY_INCONSISTENCY | Fact | DAS (req), projection layer (non-required) |
| 21 | CAPACITY_CAP_UPDATED | Fact | DAS (req), projection layer (non-required) |
| 22 | ZONE_SUPPLY_ACTION_REQUIRED | Fact | NS5 (required: false — NS5 not built in v1) |

**Events Consumed (14)**

| # | Event | Source | Endpoint |
|---|---|---|---|
| 1 | CL_CONNECTION_ACTIVATED | connection-svc | POST /capacity/connection-activated |
| 2 | CL_CONNECTION_PAUSED | connection-svc | POST /capacity/connection-paused |
| 3 | CL_DEACTIVATION_INITIATED | connection-svc | POST /capacity/deactivation-initiated |
| 4 | ALLOC_STATE_ROUTING_FAILURE | allocation-svc | POST /capacity/routing-failure |
| 5 | ALLOC_STATE_ZONE_SUPPLY | allocation-svc | POST /capacity/zone-supply |
| 6 | QUAL_STATE_NON_COMPLIANT | quality-svc | POST /capacity/quality-non-compliant |
| 7 | EXIT_ABORTED | exit-svc | POST /capacity/exit-aborted |
| 8 | EXIT_INITIATED | exit-svc | POST /capacity/exit-initiated |
| 9 | EXIT_COMPLETED | exit-svc | POST /capacity/exit-completed |
| 10 | SINGLE_PROVIDER_CONTINUITY_ACTIVE | allocation-svc | POST /capacity/single-provider-continuity-active |
| 11 | ZONE_SUPPLY_DEFICIT_SIGNAL | allocation-svc | POST /capacity/zone-supply-deficit-signal |
| 12 | P46_BREACH_BY_CONTINUITY | allocation-svc | POST /capacity/p46-breach-by-continuity |
| 13 | REMEDIATION_PLAN_SUBMITTED | allocation-svc | POST /capacity/remediation-plan-submitted |
| 14 | ZONE_PIPELINE_STATUS | NS5 (strategy-ops-svc) | POST /capacity/zone-pipeline-status (required: false — NS5 not built in v1, event may never arrive) |

**Query Endpoints:**

| Endpoint | Description |
|---|---|
| GET /capacity/{zoneId}/csp/{cspId}/device-cap | Read-only query. Returns: { cap, current, available, zoneClassification }. No state change. Consumed by ACS for ordering gate. |

**Parameter Bindings:** P55–P73, P135 (EX_ZONE_INACTIVE_PERSISTENCE — CCS owned), P144–P152

**Database Schema**

| Table | Type | Audit? |
|---|---|---|
| `zones` | Domain — zone topology | Yes |
| `csp_zone_eligibility` | Domain — per-CSP per-zone | Yes |
| `csp_zone_caps` | Domain — P46 values | Yes |
| `zone_redundancy` | Derived — redundancy state | No (rebuildable) |
| `processed_events` | Infrastructure | No |

---

### S13 — Customer Access Entitlement Service (CAES)

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `access-entitlement-svc` |
| Abbreviation | CAES |
| Governing OS | Customer Access Entitlement OS (CAEO) v1.0 |
| State store | `CustomerAccessStateStore` — primary key: `connection_id` |
| Registered in | RA v2.7 |

**Events Emitted (2)**

| # | Event | Class | Routing Targets |
|---|---|---|---|
| 1 | CAEO_ACCESS_STATE_CHANGED | Fact | SRS (req), projection layer (non-required) |
| 2 | CUSTOMER_ENTITLEMENT_EXTENDED | Fact | projection layer (non-required) |

**Events Consumed (5)**

| # | Event | Source | Endpoint |
|---|---|---|---|
| 1 | CUSTOMER_RECHARGE_CONFIRMED | customer-recharge-validator-svc | POST /access/customer-recharge-confirmed |
| 2 | CUSTOMER_RECHARGE_EXPIRED | customer-recharge-validator-svc | POST /access/customer-recharge-expired |
| 3 | CUSTOMER_PAYMENT_REVERSED | customer-recharge-validator-svc | POST /access/customer-payment-reversed |
| 4 | CL_CONNECTION_ACTIVATED | connection-svc | POST /access/connection-activated |
| 5 | CL_CONNECTION_PAUSED | connection-svc | POST /access/connection-paused |

**Parameter Bindings:** P165 (grace window), P166 (extension threshold)

**State Machine:** ENABLED ↔ BLOCKED ↔ BLOCKED_BY_SUPPLY

**Database Schema**

| Table | Type | Audit? |
|---|---|---|
| `customer_access_states` | Domain — access state per connection | Yes |
| `entitlement_records` | Domain — entitlement period tracking | Yes |
| `processed_events` | Infrastructure | No |

---

### S14 — Onboarding Service (ONB)

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `onboarding-svc` |
| Abbreviation | ONB |
| Governing spec | Onboarding Flow Spec (BDN-EX-02) |
| State store | `OnboardingStateStore` — primary key: `csp_id` |
| Registered in | RA v2.7 |

**Events Emitted (3)**

| # | Event | Class | Routing Targets |
|---|---|---|---|
| 1 | CSP_REENTRY_EVALUATED | Fact | projection layer (non-required) |
| 2 | CSP_REENTRY_APPROVED | Fact | projection layer (non-required) |
| 3 | CSP_REENTRY_DENIED | Fact | projection layer (non-required) |

**Events Consumed (1)**

| # | Event | Source | Endpoint |
|---|---|---|---|
| 1 | EXIT_COMPLETED | exit-svc | POST /onboarding/exit-completed |

**Parameter Bindings:** P133 (EX_COOLOFF_DAYS — consumed from XS exit metadata), P190 (ONB_IDENTITY_LINKAGE_RETRY_COOLING_INTERVAL)

**Key Invariants**
- Deterministic re-entry rules over exit metadata. No human judgment.
- CSP re-entry cooling-off governed by P133.

**Database Schema**

| Table | Type | Audit? |
|---|---|---|
| `reentry_evaluations` | Domain — re-entry state | Yes |
| `exclusion_records` | Domain — ban/exclusion | Yes |
| `identity_linkages` | Domain — identity cross-reference | Yes |
| `processed_events` | Infrastructure | No |

---

### NS1 — Recharge Validator Surface

See [S02](#s02--recharge-validator-rv) above. Named surface, not a service.

---

### NS2 — Customer Recharge Validator Surface

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `customer-recharge-validator-svc` |
| Abbreviation | CRV |
| Governing spec | CRV-SPEC-01 v1.0 |
| State store | None — named surface, no canonical state |
| Registered in | RA v2.7 |

**Events Emitted (3)**

| # | Event | Class | Routing Targets |
|---|---|---|---|
| 1 | CUSTOMER_RECHARGE_CONFIRMED | Fact | CAES (req) |
| 2 | CUSTOMER_RECHARGE_EXPIRED | Fact | CAES (req) |
| 3 | CUSTOMER_PAYMENT_REVERSED | Fact | CAES (req) |

**Events Consumed:** None (receives from payment gateway)

**Parameter Bindings:** P167 (expiry check interval), P168 (clock skew tolerance)

**Key Invariants:** Canonicalization only. No business logic. Mirrors RECHARGE_VALIDATOR architecture.

---

### NS3 — Telemetry Pipeline Surface

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `telemetry-pipeline-svc` |
| Abbreviation | NS3 |
| Type | Named Surface (infrastructure ingress) |

**Events Emitted (1)**

| # | Event | Class | Routing Targets |
|---|---|---|---|
| 1 | TELEMETRY_SNAPSHOT_AVAILABLE | Fact | QS (req) |

**Scope constraint:** NS3 may emit only telemetry availability facts. It must not emit domain decisions.

---

### NS4 — Configuration & Parameter Propagation Surface

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | `config-svc` |
| Abbreviation | NS4 |
| Type | Named Surface (governance/config) |

**Events Emitted (2)**

| # | Event | Class | Routing Targets |
|---|---|---|---|
| 1 | SYSTEM_CHANGE_NOTICE | Fact | CSP App via API Gateway (non-required) |
| 2 | CHANGE_ACKNOWLEDGED | Fact | projection layer (non-required) |

**Scope constraint:** NS4 is a governance/config surface. It may emit only parameter-change propagation facts. It is not a domain service.

---

### NS5 — Strategy & Operations Surface

**Identity**

| Field | Value |
|---|---|
| Kubernetes name | Not deployed in v1 (ops dashboard / manual process) |
| Abbreviation | NS5 |
| Type | Named Surface (architectural interface) |

**Events Emitted (1)**

| # | Event | Class | Routing Targets |
|---|---|---|---|
| 1 | ZONE_PIPELINE_STATUS | Fact | CCS (required: false — NS5 not built in v1) |

**Events Consumed (1)**

| # | Event | Source | Endpoint |
|---|---|---|---|
| 1 | ZONE_SUPPLY_ACTION_REQUIRED | CCS | (ops dashboard — not HTTP endpoint in v1) |

**Scope constraint:** NS5 exists as an architectural interface. In v1, consumption is via ops dashboard / manual process. Future: automated strategy service. NS5 does not make allocation, routing, or quality decisions.

---

## 3. Cross-Service Dependency Matrix

### 3.1 Event Flow Summary (Emitter → Consumer count)

| Emitter | Consumers | Total Outbound Events |
|---|---|---|
| CLS | DAS, QS, CS, CCS, ACS, CAES, projections | 9 |
| RV | CLS | 2 |
| DAS | CLS, QS, ES, CCS, XS, projections | 12 |
| QS | ES, DAS, CIS, CS, CCS, XS, projections | 8 |
| ES | CS, DAS, CIS, projections | 4 |
| CS | PS, projections | 7 |
| PS | XS, CS, projections | 7 |
| XS | CLS, DAS, CS, ACS, CCS, ONB, projections | 9 |
| ACS | CS, XS, PS, ES, projections | 12 |
| CIS | DAS, ES, XS, CS, projections | 7 |
| SRS | QS, projections | 11 |
| CCS | DAS, XS, NS5, projections | 22 |
| CAES | SRS, projections | 2 |
| ONB | projections | 3 |
| CRV | CAES | 3 |

### 3.2 Economic Spine Sequence

The critical path for economic computation flows through these services in order:

```
QS (EVALUATION_CYCLE_CLOSED)
  → ES (ENFORCEMENT_POSTURE_UPDATED)
    → CS (COMP_ENTITLEMENT_UPDATED → SETTLEMENT_LOCKED)
      → PS (payment execution)
```

All economic spine consumers are `required: true`. A break in this chain halts economic computation.

### 3.3 Exit Cascade Sequence

```
XS (EXIT_INITIATED)
  → DAS (routing holds)
  → CS (settlement prep)
  → ACS (retrieval trigger)
  → CCS (coverage recompute)
XS (EXIT_STAGE_CHANGED) → stage-specific consumers
XS (EXIT_COMPLETED)
  → DAS (release holds)
  → CS (final settlement)
  → ACS (custody finalization)
  → CCS (eligibility cleanup)
  → ONB (re-entry metadata)
```

### 3.4 Intervention Chain

```
ES (CAPABILITY_RESET_TRIGGERED)
  → CIS (CI_INTERVENTION_PLAN_ASSIGNED → ... → CI_RECOVERY_CONFIRMED or CI_EXIT_RECOMMENDED)
    → ES (RESET_CLEARED on recovery)
    → XS (exit on failure)
```

### 3.5 Customer Access Chain (New in v2.7)

```
CRV (CUSTOMER_RECHARGE_CONFIRMED/EXPIRED/REVERSED)
  → CAES (CAEO_ACCESS_STATE_CHANGED)
    → SRS (classification input)
    → projections (customer app visibility)
```

---

## 4. Distributed Read Layer Rules

**Purpose:** SB-05 mandates no standalone Read Model Service. Read model capability is implemented as per-service projection layers plus Snowflake for cross-service analytics. This section captures the invariants that formerly governed the standalone RMS, now enforced at the distributed projection layer and config/SPR layer.

### 4.1 Invariants (formerly RMS invariants)

- **RM-03:** Projections are read-only — no state-changing events into the OS universe. No projection layer may emit events that trigger governance decisions.
- **RM-05:** No governance decision may rely on projection data. Projections are non-authoritative.
- **RM-06:** Projections may not infer authoritative business state from absence of events.
- **VM-07:** SUPPRESSED fields per Visibility OS §4.3 must not be re-exposed by any projection layer.

### 4.2 SYSTEM_CHANGE_NOTICE and CHANGE_ACKNOWLEDGED

These notifications are emitted by the config/SPR layer (not by any service). They are delivered to the CSP App via API Gateway. No service may emit SYSTEM_CHANGE_NOTICE or CHANGE_ACKNOWLEDGED.

### 4.3 Key Projections (from Visibility OS v1.3)

Each service that needs read models builds its own projections in its `projection/` package:

- L1 (P81): CSP_CONNECTION_VIEW, CSP_ENFORCEMENT_VIEW, OPERATIONAL_ALERTS_VIEW, SYSTEM_HEALTH_VIEW
- L2 (P82): CSP_QUALITY_VIEW, CSP_EARNINGS_VIEW, CSP_EXPOSURE_VIEW, ZONE_HEALTH_VIEW
- L3 (P83): STRATEGY_AGGREGATE_VIEW, AUDIT_TRAIL_VIEW

### 4.4 Parameter Bindings (formerly RMS)

| Parameter | Key | Binding |
|---|---|---|
| P81 | VIS_T_LATENCY_L1_MAX | Config: max event lag for L1 projections |
| P82 | VIS_T_LATENCY_L2_MAX | Config: max event lag for L2 projections |
| P83 | VIS_T_LATENCY_L3_MAX | Config: max event lag for L3 projections |
| P84 | VIS_T_STALE_MAX_DURATION | Config: universal UNAVAILABLE threshold (3x tier max) |
| P85 | VIS_T_AUDIT_RETENTION_DAYS | Config: minimum audit trail retention period |
| P86 | VIS_N_ALERT_ROUTING_FAILURE | Config: routing failure count triggering alert escalation |
| P87 | VIS_T_EXPOSURE_DIRECTION_WINDOW | Config: rolling window for exposure band direction |
| P88 | VIS_N_R3_ZONE_IDENTITY_MIN_CSP | Config: min CSP count before CSP-identifiable R3 metrics |
| P112 | RMS_MAX_UPDATING_CHIP_DURATION | Config: max UPDATING chip duration |
| P164 | VIS_CHANGE_NOTICE_BUFFER | Config: change notice buffering window |

### 4.5 Implementation Notes

- Every service's `projection/` package builds local denormalized views from its own events + consumed events.
- Cross-service analytics and aggregate views are built in Snowflake, not in any service.
- All projection routing entries use `required: false` — dispatch failure to a projection layer never blocks the emitting service.
- No `rms-svc` Kubernetes deployment exists. The `rms/` directory is removed from the platform.

---

## Appendix A — Flyway Migration Plan Per Service

Every service follows this migration sequence. Version numbers are illustrative — actual versions track the service's own release cadence.

| Migration | Purpose | All Services? |
|---|---|---|
| V1 | `audit_trigger_fn()` function | Yes |
| V2 | Domain tables (state machine root, domain entities) | Yes |
| V3 | Audit tables (`{table}_audit`) + triggers for audited tables | Yes (only for tables classified "Yes" in DB schema) |
| V4 | `processed_events` table + indexes | Yes |
| V5 | Indexes on domain tables (event_id columns, foreign keys) | Yes |
| V6+ | Service-specific (additional domain tables, enum types, seed data) | Per service |

**namastack-managed tables (auto-created — do NOT create manually):**
- `outbox_records` — created by namastack-outbox Flyway migration (producer-side dispatch tracking)

---

## Appendix B — Parameter Binding Quick Reference

| Service | SPR Sections | Parameter Count |
|---|---|---|
| CLS | §8 (P74–P80), P174 | 8 |
| DAS | §6 (P40–P54), §SPR v1.8 §E (P138–P143), P141, P142, P187 (DA_REALLOC_STARVATION_CYCLES), external reads: P55–P58 (CCS) | 23 |
| QS | §1 (P01–P05, P17–P18), §SPR v1.8 §B (P122–P131), §SPR v1.13 §13b (P177–P186) | 29 |
| ES | §2 (P06–P08, P15), §SPR v1.7 §13 (P110), §SPR v1.8 §J (P162–P163), external reads: P101, P108 | 9 |
| CS | §3 (P09–P14, P16, P16b–P16c), §SPR v1.7 (P111), §14 (RC-01–RC-07) | 17 |
| PS | §SPR v1.8 §H (P158), §SPR v1.12 (P175, P176), §SPR v1.17 (P192) | 4 |
| XS | §5 (P23–P39), §SPR v1.8 §C (P132–P134), P135 (external read, Capacity OS owned), §SPR v1.9 (P170–P171), §SPR v1.10 (P172) | 24 |
| ACS | §4 (P19–P22), §SPR v1.7 (P113), §SPR v1.8 §I (P159–P161), external read: P46 (CCS) | 9 |
| CIS | §12 (P101–P106, P108–P109; P107 retired), §SPR v1.8 §D (P136–P137), §13d (P188–P189) | 12 |
| SRS | §11 (P89–P100), §SPR v1.8 §G (P153–P157), §SPR v1.10 (P173), P155 (P_SR_REOPEN_WINDOW), P173 (P_SR_MAX_HANDOFF_COUNT) | 18 |
| CCS | §7 (P55–P73), P135 (EX_ZONE_INACTIVE_PERSISTENCE, CCS owned), §SPR v1.8 §F (P144–P152) | 29 |
| Distributed Read Layer | §9 (P81–P88), §SPR v1.7 (P112), §SPR v1.8 §K (P164) | 10 |
| CAES | §SPR v1.8 §M (P165–P166) | 2 |
| ONB | P133 (consumed from exit metadata), P190 (ONB_IDENTITY_LINKAGE_RETRY_COOLING_INTERVAL, SPR §13d) | 2 |
| CRV | §SPR v1.8 §N (P167–P168) | 2 |

---

## Appendix C — Conformance Check Summary

| Check | Count | Source |
|---|---|---|
| RA canonical events | 119 canonical + 3 internal = 122 total | RA v2.14 |
| ESR canonical events | 119 canonical + 3 internal = 122 total | ESR v2.20 |
| Total services | 13 | RA v2.14 §1.1 |
| Named surfaces | 5 (NS1-NS5) | RA v2.14 §1.1 |
| Total parameter bindings (SPR v1.17) | 203 | SPR v1.17 |

---

## Version History

| Version | Date | Status | Changes |
|---|---|---|---|
| v2.6 | March 2026 | DRAFT | 15 services + 2 named surfaces. Initial scaffold with all event routing, parameter bindings, and DB schemas. |
| v2.8 | March 23, 2026 | LOCKED | **CLS Part D cross-artifact alignment.** (D1) PAUSE_DURATION_EXCEEDED reclassified from Fact to Internal — self-consumed timer event, not an external Fact. (D3) CLS consumed events: CUSTODY_CONFIRMED removed — CLS no longer consumes this event; consumed count 6→5. ACS S09 CUSTODY_CONFIRMED routing targets updated: CLS removed, PS+XS added per ESR consumer list. CLS emitted events annotation updated to reflect 2 Internal + 7 Fact = 9 total. |
| v2.7 | March 20, 2026 | LOCKED | **Fix 1:** Removed standalone RMS (S13) per SB-05. Service count now 14 + 2 named surfaces. Created Distributed Read Layer Rules (§4) with RM-03, RM-05, RM-06, VM-07 invariants. Replaced all RMS routing targets with "projection layer (non-required)". SYSTEM_CHANGE_NOTICE/CHANGE_ACKNOWLEDGED emitter reassigned to config/SPR layer. RMS parameter bindings (P81–P88, P112, P164) moved to §4.4. RMS row removed from Cross-Service Dependency Matrix; replaced with "projections" in all consumer lists. **Fix 2:** Updated 11 OS version references (CL OS v1.2, D&A OS v1.4, Quality OS v1.9, Compensation OS v1.9, Payment OS v1.7, Exit OS v1.7, ACS v1.5, CI OS v1.1, SR OS v1.1, Capacity OS v1.2, Visibility OS v1.3). **Fix 3:** Added missing payload fields — RECHARGE_CONFIRMED: detection_source; INSTALLATION_FAILED/REQUEST_EXPIRED: failure_subreason_code/source/confidence; COMPLAINT_RESOLUTION_SIGNAL: lineage_id/is_reopen/reopen_count. **Fix 4:** Added missing DAS parameter bindings (P141, P142, P_DA_REALLOC_STARVATION_CYCLES) and SRS parameter bindings (P155 P_SR_REOPEN_WINDOW, P173 P_SR_MAX_HANDOFF_COUNT). Updated DAS param count 21→24, SRS param count 18→20. |
| v2.9 | March 23, 2026 | LOCKED | **Payment OS v1.8 amendment.** S07 PS emitted events 2→5: +WITHDRAWAL_INITIATED (Fact, projection layer non-required), +WITHDRAWAL_COMPLETED (Fact, projection layer + Notification Service req), +WITHDRAWAL_FAILED (Fact, projection layer + Notification Service req). P192 (PA_WITHDRAWAL_TIMEOUT) added to PS parameter bindings. `withdrawal_records` table added to PS database schema. |
| v2.9.1 | March 23, 2026 | LOCKED | **Cross-artifact alignment (GAP-15, GAP-12/17, GAP-07/09).** (1) EXIT_TRIGGER_USER_STATE_CHANGE removed from S03 DAS consumed events — routed to CLS per OI-XS-08/RR v1.4; DAS consumed 29→28. (2) EXIT_TRIGGER_USER_STATE_CHANGE added to S01 CLS consumed events; CLS consumed 5→6. (3) REMEDIATION_PLAN_SUBMITTED added to S03 DAS emitted events (#13, Fact, CCS req); DAS emitted 11→12. (4) Header corrected: RA v2.8 has 114 canonical + 2 internal (not 120 canonical); service count 13 (not 14). (5) Appendix C corrected: RA and ESR counts distinguished. |
| v2.10 | March 23, 2026 | LOCKED | **Gap analysis decisions GAP-02/03/04/05/20/21.** (1) NS3 telemetry-pipeline-svc section added as named surface. (2) NS4 config-svc section added as named surface. Named surface count 2→4. (3) ASSET_LIABILITY_SETTLED moved from ACS S09 emitted (13→12) to PS S07 emitted (5→6) — single emitter rule per GAP-05. (4) WITHDRAWAL_COMPLETED and WITHDRAWAL_FAILED Notification Service routing changed from req to non-required per GAP-04. (5) Header updated: 13 services + 4 named surfaces, governed by RA v2.9, RR v1.6. (6) Cross-Service Dependency Matrix: PS emitted 2→6, ACS emitted 13→12. |
| v2.11 | March 23, 2026 | LOCKED | **Devender review — 16 scaffold gaps (GAP-A1 through GAP-F1).** (GAP-A1) PS S07 emitted: +LIABILITY_AUTO_ADJUSTED (Internal, audit only); emitted 6→7. (GAP-B1) CL_CONNECTION_ACTIVATED routing: +CAES (req). (GAP-B2) CL_CONNECTION_PAUSED routing: +CAES (req). (GAP-B3) CL_CONNECTION_DEACTIVATED routing: +QS (req). (GAP-B4) QUAL_STATE_AT_RISK routing: +CIS (req). (GAP-B5) QUAL_STATE_NON_COMPLIANT routing: +CIS (req). (GAP-B6) QUAL_STATE_COMPLIANT routing: +CIS (req). (GAP-B7) EXIT_INITIATED routing: +CIS (req). (GAP-C1) CCS S12 consumed: +REMEDIATION_PLAN_SUBMITTED; consumed 12→13. (GAP-C2) PS S07 consumed: +CUSTODY_CONFIRMED; consumed 9→10. (GAP-D1) ACS S09 CUSTODY_CONFIRMED routing: removed XS (req) per RR v1.6; PS (req) + projection layer only. (GAP-D2) CL_CONNECTION_REQUESTED routing: +QS (req) per QS build spec v1.3.2. (GAP-E1) Dependency matrix DAS outbound count 11→12. (GAP-E2) Dependency matrix CLS consumers: removed ES. (GAP-E3) Dependency matrix CLS consumers: +CAES. (GAP-F1) Appendix B CLS param count 7→8, +P174. |
| v2.12 | March 23, 2026 | LOCKED | **CCS Step 1 — NS5 registration.** (1) NS5 strategy-ops-svc section added as named surface. Named surface count 4→5. (2) CCS S12 emitted +ZONE_SUPPLY_ACTION_REQUIRED (Fact, NS5 non-required); emitted 21→22. (3) CCS S12 consumed +ZONE_PIPELINE_STATUS from NS5 (non-required); consumed 13→14. (4) Dependency matrix CCS consumers: +NS5. (5) Appendix C updated: RA v2.13, ESR v2.18, 5 named surfaces. (6) Header updated: 13 services + 5 named surfaces, governed by RA v2.13, ESR v2.18, RR v1.7. |
| v2.13 | March 23, 2026 | LOCKED | **Task 7: CUSTODY_PATTERN_UPDATED routing fix.** ACS S09 CUSTODY_PATTERN_UPDATED routing updated from "projection layer (non-required)" to "ES (req), projection layer (non-required)" — ES is required consumer per ACS OS v1.5 §6.3 and Enforcement OS dependency. Aligns with ESR v2.18 and RR v1.8. |
| v2.14 | March 24, 2026 | LOCKED | **Dry-run audit — 29 issues resolved.** (1) CIS S10: deregistered CI_RESET_STARTED + CI_INTERVENTION_EXTENDED, emitted 9→7, CI_TERMINATED_BY_EXIT routing DAS→ES+CS, governing OS v1.1→v1.3. (2) DAS S03 consumed 28→26. (3) ES S05 consumed 10→12 (+CI_TERMINATED_BY_EXIT, +CUSTODY_PATTERN_UPDATED). (4) CS S06 consumed 15→16. (5) QS S04 consumed +FIRST_RESPONSE_MISSED. (6) XS EXIT_TRIGGER_USER_STATE_CHANGE DAS→CLS. (7) Event counts 124→122. (8) OS versions: CLS v1.3, QS v1.10, CCS v1.3. (9) GAP-20/21 XS req promotions. (10) Dependency matrix + intervention chain updated. |
| v2.15 | March 24, 2026 | LOCKED | **SD Final Batch response.** (1) CCS S12 governing OS v1.3→v1.4 (P55 authorized + candidateCount guard removed). (2) QS S04 database schema: +complaint_resolution_data, +customer_rating_data, +connection_tracking (3 tables added per SD Item 4B). (3) Header ESR ref v2.18→v2.19. (4) Appendix C ESR ref updated. |
| v2.16 | March 24, 2026 | LOCKED | **PS Build Spec v1.4 addendum.** S07 PS database schema: +csp_bank_accounts table (bank account registration for withdrawal). |
| v2.17 | March 27, 2026 | DRAFT | **v2.1 execution-layer alignment.** (1) §1.2 Maven: Spring Modulith → namastack-outbox-spring-boot-starter. (2) §1.3 Config: Spring Modulith config → namastack-outbox + Permit.io + Glue config. v2.1 infrastructure table added (namastack, Permit.io PDP, App Mesh/Envoy, Glue, dedicated RDS, Fivetran CDC). (3) Appendix A: event_publication/event_publication_archive → outbox_records (namastack-managed). (4) All @EventListener references → "self-consumed within service boundary". (5) Header: governed by Backend Architecture v2.1, RA v2.14, ESR v2.20, RR v1.11, CEF v2.0. No service inventory, event surfaces, parameter bindings, state stores, or Appendix B param counts changed. |

---

*Engineering System Scaffold v2.17 | March 27, 2026 | DRAFT | Wiom Internal*

