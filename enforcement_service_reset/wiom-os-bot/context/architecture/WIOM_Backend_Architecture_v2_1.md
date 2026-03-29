# WIOM PLATFORM — Backend Architecture Design

**namastack-outbox · HTTP Routing Registry · Spring Boot · App Mesh · Permit.io · Glue Schema Registry · PostgreSQL · Snowflake**

Technical Architecture Document
Version 2.1 | March 2026
Classification: Confidential

---

## Table of Contents

1. [Executive Summary](#1-executive-summary)
2. [Architectural Principles](#2-architectural-principles)
3. [High-Level Architecture](#3-high-level-architecture)
4. [Service Architecture (Internal)](#4-service-architecture-internal)
5. [Integration Layer: namastack-outbox + HTTP Routing Registry](#5-integration-layer-namastack-outbox--http-routing-registry)
6. [Service Boundary Enforcement (App Mesh + Permit.io)](#6-service-boundary-enforcement-app-mesh--permitio)
7. [Snowflake Audit Trail (via Fivetran)](#7-snowflake-audit-trail-via-fivetran)
8. [AI Agent](#8-ai-agent)
9. [Observability](#9-observability)
10. [Deployment Architecture](#10-deployment-architecture)
11. [Platform Truth Validation](#11-platform-truth-validation)
12. [Recovery and Replay (Truth 8)](#12-recovery-and-replay-truth-8)
13. [Cross-Domain Coordination Patterns (Truth 10)](#13-cross-domain-coordination-patterns-truth-10)
14. [Explicit Compromises and Trade-Offs](#14-explicit-compromises-and-trade-offs)
15. [Summary](#15-summary)

---

## 1. Executive Summary

This document defines the backend architecture for the WIOM Platform, designed to honour the eleven Platform Truths that govern system behaviour. The architecture uses **HTTP-based Spring Boot microservices**, **namastack-outbox** for transactional event capture and outbox management, a **centralized HTTP Routing Registry** for decoupled service-to-service communication, **AWS Glue Schema Registry** for runtime event contract governance, **dedicated PostgreSQL database instances per service**, **AWS App Mesh** for mTLS encryption and traffic observability, **Permit.io** for service-to-service authorization, **Fivetran** for CDC-based event replication, and **Snowflake** as an append-only analytical data warehouse and audit trail.

The design ensures that each domain owns its truth, every important business change is recorded as an immutable event via namastack-outbox's transactional outbox pattern, and all parts of the system react to the same shared history — without requiring a message bus.

**What this architecture eliminates:**

| Eliminated | How |
|---|---|
| Kafka / EventBridge / message bus | namastack-outbox + HTTP Routing Registry + Fivetran replaces the entire message pipeline |
| Custom outbox table + DDL | namastack-outbox uses explicit schema management via Flyway/Liquibase migrations |
| Outbox relay / poller code | Fivetran syncs the outbox table directly; namastack handles polling internally |
| Custom event serialization + validation code | namastack-outbox serializes to JSON via Jackson automatically; Glue Schema Registry validates at runtime |
| Hardcoded service-to-service calls | Routing registry decouples producers from consumers — config, not code |
| Manual retry logic | namastack-outbox provides configurable retry policies (exponential, fixed, linear, jittered) |
| Custom ThreadLocal propagation | Micrometer Tracing puts traceId in MDC automatically |
| Redeployment for routing changes | Update Redis, all services hot-reload via pub/sub — zero downtime |

---

## 2. Architectural Principles

The following principles translate the WIOM Platform Truths into concrete engineering constraints:

| Principle | Description | Platform Truth Alignment |
|---|---|---|
| Single Domain Ownership | Each bounded context (service) is the sole authority for its data, with a dedicated database instance. No cross-database access. | Truth 2, 3 |
| Facts Over Commands | State changes are published as immutable domain events via Spring's `ApplicationEventPublisher`. Consumers react; they do not negotiate. | Truth 1, 3, 4 |
| HTTP Routing via Registry | Services do not call each other directly for state changes. A centralized routing registry determines which services receive events via HTTP dispatch. Business code is unaware of consumers. | Truth 4, 10 |
| Enforced Service Boundaries | Permit.io controls which services can communicate (authorization). AWS App Mesh provides mTLS encryption and traffic observability. Both layers together enforce domain ownership. | Truth 2, 10 |
| Append-Only Audit Trail | Every domain event persisted by namastack-outbox is synced to Snowflake via Fivetran. History is never overwritten. | Truth 1, 7, 8 |
| Schema-Governed Contracts | All event payloads are defined as Java records (compile-time enforcement) and validated at runtime against versioned schemas in AWS Glue Schema Registry. Same fact, same meaning. | Truth 9 |
| Views Derived from Facts | Dashboards and APIs are read projections. They never mutate domain truth. | Truth 5, 6 |
| Observability by Design | Distributed tracing (Micrometer + OpenTelemetry), structured logging, and event causation chains are first-class citizens. | Truth 7 |
| Platform-Governed Visibility | Role-based access is enforced centrally, not by individual clients. | Truth 11 |

---

## 3. High-Level Architecture

### 3.1 System Layers

The WIOM backend is organised into four horizontal layers, each with a clear responsibility boundary:

| Layer | Purpose | Key Technologies |
|---|---|---|
| API Gateway Layer | Ingress routing, authentication, rate limiting, role-based visibility enforcement | AWS API Gateway / Kong, OAuth 2.0 + JWT |
| Service Mesh Layer | mTLS encryption, traffic observability, Envoy sidecar injection | AWS App Mesh (Envoy sidecars) |
| Authorization Layer | Service-to-service authorization — which services can call which endpoints. Centralized policy management with real-time enforcement via local PDP sidecar. | Permit.io (OPA/OPAL-based PDP) |
| Service Layer | Domain-owned microservices exposing HTTP APIs, publishing domain events via namastack-outbox | Java 21, Spring Boot 3.x, namastack-outbox, PostgreSQL 16 |
| Integration Layer | HTTP Routing Registry for decoupled service-to-service dispatch; namastack-outbox for transactional event capture; Glue Schema Registry for runtime event contract validation | Redis (routing registry), namastack-outbox, AWS Glue Schema Registry, HTTP/REST |
| Analytics Layer | Append-only historical record, audit trail, BI/reporting, AI Agent queries | Snowflake, Fivetran (CDC), dbt |

#### 3.1.1 API Gateway backend mapping

Client traffic (Client → API Gateway → services) is configured **OpenAPI-driven**: a single gateway OpenAPI spec declares which paths are exposed and which backend service URL each path uses. **No Terraform** is used for API Gateway or gateway backend targets; the API is created or updated via AWS CLI (`import-rest-api`, `put-rest-api`) or AWS Console from the OpenAPI file.

**Path prefix → backend service:** Each path prefix under `/api/` maps to one backend service (hostname). Examples: `/api/connections` → connection-svc, `/api/allocations` → allocation-svc, `/api/quality` → quality-svc, `/api/enforcement` → enforcement-svc, `/api/compensation` → compensation-svc, `/api/payments` → payments-svc, `/api/assets` → custody-svc, `/api/exits` → exit-svc, `/api/zones` → capacity-svc. The backend URL pattern is `http://{service-name}:8080` for in-mesh (e.g. Kubernetes service DNS), or the chosen VPC Link / internal base URL per environment. The gateway OpenAPI spec carries the integration (e.g. `x-amazon-apigateway-integration` for REST API) with `uri` set to the backend for each path or path prefix.

### 3.2 Domain Services Inventory

> **NOTE (March 25, 2026):** The service inventory below is illustrative — written as a technology blueprint before the full OS universe was locked. The authoritative service registry is **RA v2.13 Section 1.1** (13 services + 5 named surfaces). Canonical event names are defined in **RA v2.13 Section 3.6** and **ESR v2.19**. The service names, event names, and inventory count below do not reflect the current system. Use RA, not this section, for service enumeration.

Each service maps to a single bounded context and owns a dedicated PostgreSQL database instance:

| Service | Domain Ownership | Key Events Published |
|---|---|---|
| Connection Service | Customer connections, SIM/eSIM lifecycle | ConnectionActivated, ConnectionSuspended, ConnectionTerminated |
| Allocation Service | Data/voice allocation plans and entitlements | AllocationAssigned, AllocationExhausted, AllocationRenewed |
| Quality Service | Network quality metrics and SLA thresholds | QualityThresholdBreached, QualityRestored, QualityScoreRecorded |
| Earnings Service | Partner and agent earnings calculations | EarningsCalculated, EarningsAdjusted, CommissionApproved |
| Payments Service | Payment processing, invoicing, reconciliation | PaymentReceived, PaymentFailed, RefundIssued |
| Custody Service | Device custody, asset tracking | DeviceAssigned, DeviceReturned, CustodyTransferred |
| Identity Service | User identity, KYC, authentication | UserRegistered, KYCVerified, RoleAssigned |
| Notification Service | Multi-channel notification orchestration | NotificationSent, NotificationFailed, PartnerNotified |

### 3.3 How Services Communicate

```
┌─────────────────────────────────────────────────────────────────┐
│                      API Gateway (JWT/OAuth)                     │
└──────────────────────────────┬──────────────────────────────────┘
                               │
┌──────────────────────────────┼──────────────────────────────────┐
│                     AWS App Mesh (mTLS)                          │
│                                                                  │
│  ┌──────────────┐     HTTP      ┌──────────────┐                │
│  │ Quality Svc  │──────────────▶│ Earnings Svc │                │
│  │              │  (via Routing  │              │                │
│  │ [namastack   │   Registry)    │ [namastack   │                │
│  │  Outbox]     │                │  Outbox]     │                │
│  │  ┌────────┐  │                │  ┌────────┐  │     HTTP       │
│  │  │Postgres│  │                │  │Postgres│  │───────────────▶│
│  │  └────────┘  │                │  └────────┘  │  (via Routing  │
│  └──────────────┘                └──────────────┘   Registry)    │
│                                                                  │
│                    ┌──────────────┐                              │
│                    │ Redis        │                              │
│                    │ (Routing     │                              │
│                    │  Registry)   │                              │
│                    └──────────────┘                              │
│                                                                  │
│                    ┌──────────────┐      ┌──────────────┐       │
│                    │ Fivetran CDC │─────▶│  Snowflake   │       │
│                    │ (per-service │      │  (Audit +    │       │
│                    │  Postgres)   │      │   AI Agent)  │       │
│                    └──────────────┘      └──────────────┘       │
└─────────────────────────────────────────────────────────────────┘
```

---

## 4. Service Architecture (Internal)

### 4.1 Canonical Service Structure

Every WIOM microservice follows a consistent internal structure:

| Package / Module | Responsibility |
|---|---|
| `api` (Controller layer) | HTTP REST endpoints. Validates inbound requests, delegates to the domain layer. Never contains business logic. |
| `domain` (Service + Model) | Core business logic and state transitions. This is where truth is decided (Truth 3). Contains domain entities, value objects, and domain services. Publishes domain events via Spring's `ApplicationEventPublisher`. |
| `events` (Domain Events) | Domain event definitions as Java records implementing `DomainEvent`. Event shape is enforced at compile time (Java records) and validated at runtime (Glue Schema Registry). |
| `persistence` (Repository layer) | JPA/Spring Data repositories backed by PostgreSQL. Each service owns a dedicated database instance exclusively (Truth 2). |
| `projection` (Read Models) | Optimised read views for API queries. Derived from domain state, never the source of truth (Truth 5, 6). |
| `routing` (HTTP Routing Publisher) | The `HttpRoutingPublisher` component — listens to domain events via `@ApplicationModuleListener`, reads routing rules from Redis, checks authorization via Permit.io, dispatches HTTP calls to target services. Shared library across all services. |
| `authorization` (Service Auth) | Inbound request authorization via Permit.io PDP. A servlet filter verifies that the calling service is permitted to invoke the target endpoint. Shared library across all services. |
| `config` | Spring configuration: database, Redis, Permit.io, tracing, namastack-outbox settings. |

### 4.2 Database Strategy (Dedicated Instances)

Each microservice owns a fully dedicated Amazon RDS PostgreSQL instance. This provides the strongest possible isolation for domain truth ownership:

- **One RDS instance per service.** No shared database hosts. Each service has its own endpoint, credentials, and parameter group.
- **No cross-database access.** Services communicate only via HTTP APIs (governed by App Mesh) dispatched through the routing registry. Direct database connections between services are architecturally prohibited and enforced by security group rules.
- **namastack-outbox's `outbox_records` table** is co-located in each service's database. Schema is managed via Flyway migrations with explicit DDL control.
- **Every table** that records a material state change includes an `event_id` column linking it to the originating domain event.
- **Soft deletes preferred.** Rows are marked inactive; physical deletion is governed by a data retention policy.
- **Flyway** manages all schema migrations with version-controlled SQL scripts checked into each service repository.
- **Connection pooling** via HikariCP with per-service tuning based on workload profile.
- **RDS Multi-AZ** deployment for high availability. Automated backups with WAL archiving for point-in-time recovery per instance.
- **Instance sizing** is independent per service: high-throughput domains (Payments, Connections) run larger instances without affecting others.

#### Row-Level Audit Strategy

The architecture uses a **layered audit strategy**. The primary audit trail is the domain event stream (namastack-outbox → Fivetran → Snowflake). Row-level database audit tables provide a complementary layer for tables where direct state mutation tracking has operational, compliance, or debugging value beyond what the event trail captures.

**Three audit layers (from broadest to narrowest):**

| Layer | Scope | Technology | Retention |
|-------|-------|------------|-----------|
| Domain event trail | Every published domain event across all services | namastack-outbox → Fivetran → Snowflake | Permanent (Snowflake) |
| Row-level audit tables | Selected tables where state mutation must be tracked at the database level | PostgreSQL trigger → `{table}_audit` | Configurable per service (default 90 days) |
| PostgreSQL PITR | Full database state at any point in time | RDS automated backups + WAL archiving | RDS backup retention (e.g., 35 days) |

**Which tables get row-level audit triggers — full classification across all 9 services:**

| Category | Audit? | Rationale | Tables |
|----------|:------:|-----------|--------|
| **State machine root entities** | Yes | Transition history has domain and compliance value; enables local debugging without Snowflake round-trip | `connections` (CLS†), `allocations` (DAS), `sla_states` (QS†), `enforcement_postures` (ES), `enforcement_tracks` (ES), `device_custody` (ACS), `exit_states` (XS), `zones` (CCS) |
| **Financial / settlement tables** | Yes | Status changes (PROVISIONAL→FINAL, PENDING→SETTLED) must be auditable for compliance; UPDATE operations modify material financial state | `entitlements` (CS), `settlement_records` (CS) |
| **Eligibility / cap tables** | Yes | Eligibility and capacity cap changes directly affect allocation routing and CSP revenue; changes must be traceable | `csp_zone_eligibility` (CCS), `csp_zone_caps` (CCS) |
| **Pattern / risk assessment tables** | Yes | Pattern state changes (BREACH/CLEAR) drive enforcement and exit decisions; audit supports dispute resolution | `custody_patterns` (ACS) |
| **Append-only ledgers** | No | Already immutable by design — every change is a new row; auditing INSERTs on an append-only table is redundant | `credits` (CS), `deposit_ledger` (PS), `carry_fee_accruals` (ACS) |
| **Derived / cache tables** | No | Rebuildable from event replay; not authoritative state; no compliance value | `csp_zone_exposure` (DAS), `active_connection_counts` (DAS), `zone_redundancy` (CCS) |
| **Infrastructure tables** | No | Managed by namastack-outbox and idempotency framework; auditing the audit layer is circular | `outbox_records`, `processed_events` |
| **Exit sub-tracking tables** | No | Status progression (PENDING→EMITTED→CONFIRMED) is captured by the parent `exit_states` audit and by SYSTEM_DEACTIVATION domain events | `exit_connections` (XS) |
| **Domain-specific audit/history tables** | No | These tables ARE the audit — do not audit them recursively | `connection_audit_log` (CLS), `sla_assessment_history` (QS) |

† CLS already has `connection_audit_log` with a domain-specific schema (`from_state`, `to_state`, `trigger_event_id`, `trigger_event_type`, `source_service`). QS already has `sla_assessment_history`. These serve the same purpose as generic audit tables but with domain-meaningful columns — they are retained as-is and do NOT need the generic JSONB audit pattern.

**Summary — 13 audited tables across 7 services:**

| Service | Tables with audit triggers | Tables without (and why) |
|---------|---------------------------|--------------------------|
| **CLS** | `connections`† | `connection_audit_log` (is audit) |
| **DAS** | `allocations` | `csp_zone_exposure`, `active_connection_counts` (derived) |
| **QS** | `sla_states`† | `sla_assessment_history` (is audit) |
| **ES** | `enforcement_postures`, `enforcement_tracks` | — |
| **CS** | `entitlements`, `settlement_records` | `credits` (append-only) |
| **PS** | — | `deposit_ledger` (append-only) |
| **ACS** | `device_custody`, `custody_patterns` | `carry_fee_accruals` (append-only) |
| **XS** | `exit_states` | `exit_connections` (tracked by parent + events) |
| **CCS** | `zones`, `csp_zone_eligibility`, `csp_zone_caps` | `zone_redundancy` (derived) |

† Uses existing domain-specific audit table instead of generic pattern.

**Generic audit table and trigger pattern (PostgreSQL):**

Each audited table has a corresponding `{table}_audit` table. The audit table uses JSONB for `old_row` and `new_row` to avoid schema coupling — the trigger does not need updating when columns are added or renamed.

```sql
-- Audit table (one per audited domain table)
CREATE TABLE {table_name}_audit (
    audit_id    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    operation   VARCHAR(10) NOT NULL,
    changed_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    old_row     JSONB,
    new_row     JSONB
);

CREATE INDEX idx_{table_name}_audit_changed_at
    ON {table_name}_audit (changed_at);

-- Reusable trigger function (one per schema)
CREATE OR REPLACE FUNCTION audit_trigger_fn()
RETURNS TRIGGER AS $$
DECLARE
    audit_tbl TEXT := TG_TABLE_NAME || '_audit';
BEGIN
    EXECUTE format(
        'INSERT INTO %I (audit_id, operation, changed_at, old_row, new_row)
         VALUES (gen_random_uuid(), $1, now(), $2, $3)', audit_tbl
    ) USING TG_OP,
        CASE WHEN TG_OP IN ('UPDATE', 'DELETE') THEN to_jsonb(OLD) ELSE NULL END,
        CASE WHEN TG_OP IN ('INSERT', 'UPDATE') THEN to_jsonb(NEW) ELSE NULL END;
    RETURN COALESCE(NEW, OLD);
END;
$$ LANGUAGE plpgsql;

-- Attach to each audited table
CREATE TRIGGER {table_name}_audit_trg
    AFTER INSERT OR UPDATE OR DELETE ON {table_name}
    FOR EACH ROW EXECUTE FUNCTION audit_trigger_fn();
```

**Flyway integration:** Each service's Flyway migration includes the audit table DDL and trigger creation for its audited tables. The generic `audit_trigger_fn()` is created once per schema in the service's initial migration (e.g., `V1__create_audit_function.sql`), and each subsequent migration that creates a domain table also creates its `_audit` table and trigger.

**Retention policy:** Audit table rows are purged by a scheduled job after the configured retention period (default 90 days). Domain events in Snowflake provide the permanent record; row-level audit serves operational debugging and short-term compliance queries.

### 4.3 Domain Event Publishing Pattern (namastack-outbox)

When a domain service completes a state transition:

1. The domain service writes the new state AND schedules a domain event via `outbox.schedule()` — all within a single `@Transactional` method.
2. **namastack-outbox** intercepts the event and persists it in the `outbox_records` table within the **same database transaction**. They succeed or fail together — atomic consistency guaranteed.
3. After the transaction commits, namastack-outbox triggers the `HttpRoutingPublisher` (registered as an `@OutboxEventHandler`).
4. The `HttpRoutingPublisher` **validates the event payload** against the versioned schema in AWS Glue Schema Registry. If validation fails, the event is marked as failed and an alert is raised — preventing malformed data from propagating.
5. The `HttpRoutingPublisher` reads routing rules from the Redis-backed registry.
6. For each target, the publisher **checks Permit.io** to verify that the source service is authorized to call the target service and endpoint. If denied, the call is blocked and an alert fires.
7. Authorized targets receive synchronous HTTP calls. The target service's inbound authorization filter independently verifies the caller via Permit.io (double-check).
8. If a required target fails, the exception propagates to namastack-outbox. The event stays marked as incomplete in `outbox_records` and is retried per the configured retry policy.
7. **Fivetran** syncs each service's `outbox_records` table to Snowflake via CDC — completing the audit trail.

**Business code has zero awareness** of the outbox, routing registry, HTTP dispatch, or Snowflake. It schedules an event via outbox. Everything else is automatic.

### 4.4 Business Code Example

```java
// --- Quality Service: business code publishes a domain event ---

@Service
@RequiredArgsConstructor
public class QualityCheckService {

    private final QualityRepository qualityRepo;
    private final Outbox outbox;

    @Transactional
    public void recordScore(String connectionId, int score) {
        qualityRepo.updateScore(connectionId, score);

        outbox.schedule(new QualityScoreRecorded(
            UUID.randomUUID().toString(),
            "Connection",                 // aggregateType — the domain aggregate
            connectionId,
            score,
            score < 70 ? "degraded" : "healthy",
            MDC.get("actor"),             // actor — who/what triggered this (user ID, system, scheduler)
            MDC.get("traceId"),           // correlationId from Micrometer
            MDC.get("causationEventId"),  // causationId from inbound header (null if root)
            Instant.now()
        ));
    }
}

// --- Domain Event: carries correlationId and causationId as fields ---

public record QualityScoreRecorded(
    String eventId,
    String aggregateType,
    String connectionId,
    int score,
    String status,
    String actor,
    String correlationId,
    String causationId,
    Instant occurredAt
) implements DomainEvent {
    @Override
    public String getEventType() {
        return "QualityScoreRecorded";
    }
}

// --- Earnings Service: receives HTTP call, puts IDs in MDC ---

@RestController
@RequiredArgsConstructor
public class EarningsController {

    private final EarningsService earningsService;

    @PostMapping("/earnings/adjust")
    public ResponseEntity<?> adjust(
            @RequestBody AdjustRequest req,
            @RequestHeader("X-Correlation-Id") String corrId,
            @RequestHeader("X-Causation-Event-Id") String causeId,
            @RequestHeader("X-Source-Service") String sourceService) {

        MDC.put("traceId", corrId);
        MDC.put("causationEventId", causeId);
        MDC.put("actor", sourceService);

        earningsService.adjustRate(
            req.connectionId(), req.newRate(), req.reason());
        return ResponseEntity.ok().build();
    }
}
```

### 4.5 Event Envelope Standard

All WIOM domain events carry the following information, propagated via HTTP headers and event payload:

| Field | Carried In | Description |
|---|---|---|
| `eventId` | Payload | Globally unique identifier for idempotency and tracing |
| `eventType` | Payload + namastack-outbox metadata | Fully qualified event name (e.g., `QualityScoreRecorded`) |
| `aggregateType` | Payload (event record field) | The domain aggregate this event relates to (e.g., `Connection`, `Payment`, `Zone`). Enables Snowflake queries grouped by entity type. |
| `actor` | Payload (event record field, set from `MDC.get("actor")`) + HTTP header `X-Source-Service` | Who or what triggered the change: authenticated user ID for API-initiated actions, source service name for event-triggered actions, `"system"` or `"scheduler"` for automated processes. Stored inside `serialized_event` JSON. |
| `occurredAt` | Payload (event record field) | Timestamp when the business fact occurred |
| `correlationId` | Payload (event record field, set from `MDC.get("traceId")`) + HTTP header `X-Correlation-Id` | Traces a business workflow across multiple events and services. Stored inside `serialized_event` JSON. |
| `causationId` | Payload (event record field, set from `MDC.get("causationEventId")`) + HTTP header `X-Causation-Event-Id` | The eventId of the event that caused this event. Null for root events. Stored inside `serialized_event` JSON. |
| `schemaVersion` | HTTP header `X-Schema-Version` | Schema version from Glue Registry (e.g., `1.2.0`). Enables consumers to handle version-specific deserialization. |
| `payload` | HTTP body + `outbox_records.payload` | Domain-specific data conforming to the registered schema, serialized as JSON by namastack-outbox. Includes all fields above. |

**Where fields are stored:** All event fields — including `correlationId`, `causationId`, `actor`, and `aggregateType` — are fields on the Java record. namastack-outbox serializes the entire record into the `payload` column as JSON. There are no extra columns on the `outbox_records` table. In Snowflake, these fields are extracted from the JSON (e.g., `payload:correlationId::STRING`, `payload:actor::STRING`).

**How `actor` is populated in MDC:**

| Entry point | How `actor` gets into MDC | Example value |
|---|---|---|
| **API call from gateway** (root action) | A servlet filter or Spring Security integration extracts the authenticated user ID from the JWT and puts it in MDC as `actor`. | `"user-42"`, `"admin-7"` |
| **Routed event from another service** | The inbound event controller extracts the `X-Source-Service` header and puts it in MDC as `actor`. | `"quality-svc"`, `"allocation-svc"` |
| **Scheduled job / system process** | The scheduler sets `MDC.put("actor", "scheduler")` or `MDC.put("actor", "system")` before invoking the business method. | `"scheduler"`, `"system"` |

---

## 5. Integration Layer: namastack-outbox + HTTP Routing Registry

### 5.1 What namastack-outbox Gives Us

namastack-outbox provides a **transactional outbox pattern** implementation with sophisticated event handling:

- **Outbox table:** Explicit schema management via Flyway/Liquibase migrations (`outbox_records` table). Full DDL control for production deployments.
- **Transactional capture:** Events are persisted in the same transaction as the business state change. They succeed or fail together.
- **Configurable retry policies:** Exponential backoff (recommended), fixed delay, linear backoff, or jittered delays to prevent cascade failures and thundering herd problems.
- **Serialization:** Events are serialized to JSON automatically using Jackson, with support for any payload type.
- **Handler architecture:** Annotation-based handlers (`@OutboxEventHandler`) with support for typed handlers, generic handlers, and fallback handlers for permanently failed records.
- **Context propagation:** Trace IDs, tenant information, and correlation metadata flow across async boundaries via `OutboxContextProvider` implementations.
- **Adaptive polling:** Dynamically adjusts polling intervals based on workload to optimize database efficiency without manual tuning.

### 5.2 AWS Glue Schema Registry (Runtime Contract Governance)

While Java records enforce event shape at compile time, **AWS Glue Schema Registry** provides a runtime safety net that catches contract violations that compile-time checks cannot:

- **Version drift:** If Service A deploys with event library v1.3 but Service B still runs v1.2, Glue validates the payload before dispatch — catching mismatches before they cause silent data corruption.
- **Schema evolution governance:** Compatibility modes (BACKWARD or FULL) prevent a producer from publishing a breaking change, even if the code compiles.
- **Living documentation:** The registry is a queryable catalog of all event shapes, versions, and compatibility rules — usable by developers, the AI Agent, and CI/CD pipelines.
- **Cross-language safety net:** If any service is ever built in a non-Java language, the registry still enforces contracts at runtime.

#### How It Integrates

Glue Schema Registry operates **independently of EventBridge**. In this architecture, it is used by the `HttpRoutingPublisher` as a pre-dispatch validation step:

1. Each domain event type has a corresponding JSON Schema registered in Glue with strict compatibility mode.
2. Before dispatching an HTTP call, the `HttpRoutingPublisher` validates the serialized event payload against the registered schema.
3. If validation fails, the event is not dispatched. It remains in the `outbox_records` table as incomplete, an alert fires, and the publishing service must fix the schema violation before the event can be retried.
4. Schema evolution follows semantic versioning. Breaking changes require a new event type (e.g., `ConnectionActivatedV2`) rather than a schema version bump — preserving backward compatibility.

#### Schema Registration Workflow

- A **shared Maven schema library** is published per domain, containing both the Java record definitions and the corresponding JSON Schema files.
- CI/CD pipelines register schemas with Glue on deploy. A schema compatibility check runs as a build gate — incompatible changes fail the build.
- The `schemaVersion` is propagated as an HTTP header (`X-Schema-Version`) so consumers know which version of the schema to expect.

### 5.3 The HTTP Routing Publisher

namastack-outbox provides flexible handler patterns for different messaging integrations (Kafka, RabbitMQ). We implement a custom `@OutboxEventHandler` that reads routing rules from a centralized registry (Redis), validates payloads against Glue Schema Registry, and dispatches synchronous HTTP calls to target services.

This is approximately **80 lines of custom code** (including schema validation). Everything else — the outbox, the transactional capture, the retry logic, the event persistence — is handled by namastack-outbox.

```java
@Component
public class HttpRoutingPublisher {

    private final EventRouteRegistry registry;
    private final EventSchemaValidator schemaValidator;
    private final ServiceAuthorizationClient authClient;
    private final RestClient restClient;

    @Value("${spring.application.name}")
    private String sourceService;

    @OutboxEventHandler
    public void handleDomainEvent(OutboxRecord record, DomainEvent event) {
        String schemaVersion = schemaValidator.validate(
            event.getEventType(), event.getPayload());

        List<RouteTarget> targets = registry.getTargets(
            event.getEventType(), event.getPayload());

        for (RouteTarget target : targets) {
            if (!authClient.isCallPermitted(sourceService, target.service(), target.endpoint())) {
                log.error("PERMIT DENIED: {} → {} for event {}",
                    sourceService, target.service(), event.getEventType());
                continue;
            }

            try {
                restClient.method(HttpMethod.valueOf(target.method()))
                    .uri(target.url())
                    .header("X-Correlation-Id", MDC.get("traceId"))
                    .header("X-Causation-Event-Id", event.getEventId())
                    .header("X-Schema-Version", schemaVersion)
                    .header("X-Source-Service", sourceService)
                    .body(event.getPayload())
                    .retrieve()
                    .toBodilessEntity();
            } catch (Exception e) {
                if (target.required()) {
                    throw e;  // namastack-outbox marks as failed, retries per configured policy
                }
                log.warn("Optional target {} failed", target.service(), e);
            }
        }
    }
}
```

The `EventSchemaValidator` is a thin wrapper (~20 lines) around the AWS Glue Schema Registry SDK. It fetches the latest compatible schema for the event type and validates the JSON payload. Schemas are cached locally to avoid a network call on every event.

The `ServiceAuthorizationClient` is part of the shared `wiom-service-auth` library (see Section 6.3). It queries the local Permit.io PDP to check whether the source service is allowed to invoke the target service's endpoint. Decisions are cached locally with a short TTL to avoid a network call on every dispatch.

### 5.4 The Routing Registry

The routing registry is a centralized configuration store in Redis that determines which event types trigger which HTTP endpoints:

#### Redis Structure

```json
route:QualityScoreRecorded
  [{
    "condition": "payload.status == 'degraded'",
    "targets": [
      {"service": "earnings-svc",
       "url": "http://earnings-svc:8080/earnings/adjust",
       "method": "POST",
       "required": true}
    ]
  }]

route:ConnectionActivated
  [{
    "condition": null,
    "targets": [
      {"service": "earnings-svc",
       "url": "http://earnings-svc:8080/earnings/apply-rule",
       "method": "POST",
       "required": true},
      {"service": "notification-svc",
       "url": "http://notification-svc:8080/notify/welcome",
       "method": "POST",
       "required": false}
    ]
  }]

route:EarningsAdjusted
  [{
    "condition": null,
    "targets": [
      {"service": "notification-svc",
       "url": "http://notification-svc:8080/notify/partner",
       "method": "POST",
       "required": true}
    ]
  }]
```

#### Local Cache + Hot Reload

Each service loads its relevant routes into a local `ConcurrentHashMap` on startup. Redis pub/sub pushes updates when routes change. Routing decisions are nanosecond lookups against in-memory data — no Redis call on the hot path.

```java
@Component
public class EventRouteRegistry {

    private final ConcurrentHashMap<String, List<RouteConfig>> routes
        = new ConcurrentHashMap<>();
    private final RedisTemplate<String, String> redis;
    private final ObjectMapper mapper;

    @PostConstruct
    public void loadRoutes() {
        Set<String> keys = redis.keys("route:*");
        for (String key : keys) {
            String eventType = key.replace("route:", "");
            String json = redis.opsForValue().get(key);
            routes.put(eventType, parseConfig(json));
        }
        log.info("Loaded {} event routes from Redis", routes.size());
    }

    @RedisListener(channel = "route-updates")
    public void onRouteUpdate(String eventType) {
        String json = redis.opsForValue().get("route:" + eventType);
        if (json != null) {
            routes.put(eventType, parseConfig(json));
        } else {
            routes.remove(eventType);
        }
    }

    public List<RouteTarget> getTargets(String eventType, JsonNode payload) {
        return routes.getOrDefault(eventType, List.of()).stream()
            .filter(c -> c.condition() == null
                || evaluateCondition(c.condition(), payload))
            .flatMap(c -> c.targets().stream())
            .toList();
    }
}
```

#### Why This Registry Is Powerful

- **Decoupled routing:** Quality Service doesn't know about Earnings Service. It publishes an event; the registry decides who gets called.
- **Hot-reloadable:** Update a route in Redis, all service instances pick it up within milliseconds. No redeployment.
- **Feature flags:** Temporarily disable a target by removing it from the route. Add a new consumer by adding a target. Zero code changes.
- **AI Agent's dependency graph:** The routing registry IS the system topology. The AI agent reads the same Redis keys to understand service dependencies. One config serves both runtime routing and observability.

### 5.5 The Complete Integration Stack

| Component | What It Does | Technology |
|---|---|---|
| Event capture + outbox | Persists domain events in same transaction as business logic. Tracks completion. Handles retry. | namastack-outbox with configurable retry policies |
| Schema validation | Validates event payloads at runtime against versioned schemas before dispatch. Prevents malformed events from propagating. | AWS Glue Schema Registry (JSON Schema, BACKWARD/FULL compatibility) |
| Routing registry | Centralized config: which event types trigger which HTTP endpoints, with conditions | Redis (with local `ConcurrentHashMap` cache) |
| HTTP dispatch | Validates schema, checks authorization, reads routing rules, makes synchronous HTTP calls to target services, passes correlation/causation/schema-version in headers | Custom `HttpRoutingPublisher` + Spring `RestClient` |
| Service-to-service authorization | Controls which services can call which endpoints. Policies managed centrally, enforced locally via PDP sidecar. Audit trail of every allow/deny decision. | Permit.io (OPA/OPAL-based PDP, `wiom-service-auth` shared library) |
| Service communication | Synchronous request-response between services (mTLS via App Mesh, authorized via Permit.io) | HTTP/REST (Spring Boot `RestClient`) |
| State persistence | Each service's authoritative data + namastack-outbox's `outbox_records` table | PostgreSQL (per service, dedicated RDS instance) |
| Audit delivery | Sync `outbox_records` tables to Snowflake | Fivetran (CDC connector to each PostgreSQL) |
| Audit storage | Immutable audit trail, causation queries, analytics | Snowflake |
| Observability | Tracing, causation chains, natural language root-cause analysis | Micrometer + OpenTelemetry, AI Agent querying Snowflake + routing registry |

### 5.6 Maven Dependencies

```xml
<dependencies>
    <!-- namastack-outbox: transactional outbox pattern with configurable retry policies -->
    <dependency>
        <groupId>io.namastack</groupId>
        <artifactId>namastack-outbox-spring-boot-starter</artifactId>
    </dependency>

    <!-- Micrometer Tracing: auto traceId in MDC -->
    <dependency>
        <groupId>io.micrometer</groupId>
        <artifactId>micrometer-tracing-bridge-otel</artifactId>
    </dependency>

    <!-- Redis for routing registry -->
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-data-redis</artifactId>
    </dependency>

    <!-- AWS Glue Schema Registry: runtime event contract validation -->
    <dependency>
        <groupId>software.amazon.glue</groupId>
        <artifactId>schema-registry-serde</artifactId>
    </dependency>

    <!-- WIOM shared library: Permit.io service-to-service authorization -->
    <dependency>
        <groupId>io.wiom</groupId>
        <artifactId>wiom-service-auth</artifactId>
    </dependency>
</dependencies>
```

### 5.7 namastack-outbox Configuration

```yaml
# application.yml
namastack:
  outbox:
    retry-policy: exponential      # exponential, fixed, linear, jittered
    max-retries: 5                 # maximum retry attempts
    initial-delay: PT1S            # initial delay before first retry
    max-delay: PT300S              # maximum delay between retries
    multiplier: 2.0                # exponential backoff multiplier
    jitter: 0.1                    # jitter factor to prevent thundering herd
    table-name: outbox_records     # outbox table name
    polling-interval: PT5S         # polling interval for unprocessed events
```

### 5.8 Data Flow Example

A complete end-to-end flow for a quality penalty scenario:

1. A request arrives at the **Quality Service**. Score is 68 (below threshold of 70).
2. Quality Service is `@Transactional`: updates `quality_scores` table, schedules `QualityScoreRecorded` via `outbox.schedule()`. namastack-outbox persists the event in the `outbox_records` table in the **same transaction**. COMMIT.
3. namastack-outbox's event handler triggers `HttpRoutingPublisher`.
4. `HttpRoutingPublisher` validates the event payload against the `QualityScoreRecorded` schema in Glue Schema Registry. Validation passes.
5. `HttpRoutingPublisher` reads the routing registry: *"When QualityScoreRecorded with status=degraded, call POST /earnings/adjust on earnings-svc."*
6. `HttpRoutingPublisher` checks Permit.io PDP: *"Is quality-svc authorized to invoke earnings-svc at POST /earnings/adjust?"* — **allowed**.
7. `HttpRoutingPublisher` makes the synchronous HTTP call to **Earnings Service**, passing `correlation_id`, `causation_id`, `schema_version`, and `source_service` in headers.
8. Earnings Service's `ServiceAuthorizationFilter` checks Permit.io PDP: *"Is quality-svc authorized to invoke earnings-svc at POST /earnings/adjust?"* — **allowed** (double-check).
9. Earnings Service processes the call. Is `@Transactional`: updates `earnings` table, schedules `EarningsAdjusted` via `outbox.schedule()`. namastack-outbox persists it in Earnings Service's `outbox_records` table. COMMIT.
10. Earnings Service's `HttpRoutingPublisher` validates, reads registry, checks Permit.io (earnings-svc → notification-svc: **allowed**). Makes the HTTP call to **Notification Service**.
11. **Notification Service** receives the call. Inbound filter checks Permit.io (earnings-svc → notification-svc: **allowed**). Sends email, schedules `PartnerNotified` via `outbox.schedule()`. namastack-outbox persists it. COMMIT.
12. **Fivetran** syncs each service's `outbox_records` table to Snowflake within 1–5 minutes. The audit trail is complete.

---

## 6. Service Boundary Enforcement (App Mesh + Permit.io)

Service boundaries are enforced by two complementary layers: **AWS App Mesh** handles infrastructure concerns (mTLS encryption, traffic observability), while **Permit.io** handles authorization (which services can call which endpoints). Together they ensure domain ownership is enforced at both the infrastructure and application levels.

### 6.1 App Mesh: mTLS and Traffic Observability

AWS App Mesh provides the network-level security and observability layer:

- Each microservice is registered as a **Virtual Node** in the mesh.
- Every pod runs an **Envoy sidecar** injected by the App Mesh controller.
- **mTLS** is enabled mesh-wide — all service-to-service traffic is encrypted and mutually authenticated. No service can impersonate another.
- **Traffic observability:** Envoy access logs capture every HTTP call with source service, target service, latency, HTTP status, and payload size.
- **Circuit breaking** and retry policies are configured at the mesh layer, complementing application-level Resilience4j patterns.

App Mesh does **not** enforce the service communication matrix (who can call whom). That responsibility belongs to Permit.io. App Mesh backend configurations allow all mesh-internal services to reach each other — authorization is decided at the application layer.

### 6.2 Permit.io: Service-to-Service Authorization

Permit.io is the **single source of truth** for the service communication policy. It controls which services can invoke which endpoints, managed centrally and enforced locally.

#### How It Works

1. **Policies** are defined in Permit.io's management console or API (RBAC, ABAC, or ReBAC models).
2. **OPAL** (Open Policy Administration Layer) pushes policy updates in real-time to every **PDP** (Policy Decision Point) instance.
3. Each Kubernetes pod runs a PDP sidecar (or each namespace runs a PDP deployment). The PDP is a local OPA instance pre-loaded with the latest policies.
4. The `HttpRoutingPublisher` queries the local PDP before every dispatch — a sub-millisecond localhost call.
5. The receiving service's inbound authorization filter independently queries its local PDP to verify the caller — double enforcement.

#### Service Communication Matrix (Permit.io Policies)

The communication matrix is defined as Permit.io policies, not App Mesh backend allowlists:

| Source Service | Allowed Targets | Allowed Endpoints | Policy Type |
|---|---|---|---|
| Quality Service | Earnings Service | `POST /earnings/adjust` | RBAC |
| Connection Service | Earnings Service | `POST /earnings/apply-rule` | RBAC |
| Connection Service | Allocation Service | `POST /allocation/assign` | RBAC |
| Connection Service | Notification Service | `POST /notify/welcome` | RBAC |
| Earnings Service | Notification Service | `POST /notify/partner` | RBAC |
| Allocation Service | Notification Service | `POST /notify/allocation` | RBAC |
| Payments Service | Connection Service | `POST /connection/payment-update` | RBAC |
| Payments Service | Notification Service | `POST /notify/payment` | RBAC |

Any call not matching a Permit.io policy is **denied at the application layer** and logged to Permit.io's audit trail.

#### Service Group Policies

For group-level control (e.g., preventing Wave 1 services from calling Wave 2), Permit.io's ReBAC model supports hierarchical relationships:

```
Groups (defined as Permit.io Resource Sets):
  wave1: [connection-svc, allocation-svc, quality-svc, earnings-svc, exit-svc]
  wave2: [capacity-svc, enforcement-svc, compensation-svc, payments-svc, custody-svc]
  shared: [notification-svc, identity-svc]

Policies:
  wave1 → wave2: DENY (Wave 1 services cannot call Wave 2)
  wave2 → wave1: DENY (Wave 2 services cannot call Wave 1)
  wave1 → shared: ALLOW
  wave2 → shared: ALLOW

Overrides:
  payments-svc → connection-svc: ALLOW (payment affects connection status)
```

Group policies are managed in Permit.io's UI and pushed to all PDPs in real-time. Adding a service to a group or changing a group policy takes effect across the entire platform within seconds — no redeployment required.

#### Permit.io Benefits

- **Single source of truth.** One place to define, view, and audit all service-to-service authorization policies.
- **Real-time updates.** Policy changes propagate via OPAL to all PDPs in seconds. No Terraform apply, no pod restarts, no redeployment.
- **Full audit trail.** Every allow/deny decision is logged with caller, target, endpoint, timestamp, and policy version. The AI agent can query this audit trail.
- **UI for policy management.** Non-engineers (ops, security, founders) can review and modify the communication matrix without touching code or infrastructure.
- **Endpoint-level granularity.** Policies can control not just "who can call whom" but "who can call which specific endpoint" — finer-grained than network-level enforcement.
- **AI agent integration.** The AI agent can query Permit.io's API to understand the live authorization topology alongside the routing registry and event schemas.

### 6.3 Shared Library: `wiom-service-auth`

The Permit.io integration is packaged as a shared Maven library (`wiom-service-auth`) that all services include. The library provides two components: an **outbound authorization check** (used by the `HttpRoutingPublisher`) and an **inbound authorization filter** (applied to all incoming HTTP requests).

#### Library Structure

```
wiom-service-auth/
├── src/main/java/io/wiom/auth/
│   ├── ServiceAuthorizationClient.java    # Outbound: checks before dispatch
│   ├── ServiceAuthorizationFilter.java    # Inbound: checks on request receipt
│   ├── PermitPdpClient.java              # Thin wrapper around Permit.io PDP HTTP API
│   ├── AuthorizationDecision.java         # Result record (allowed, denied, reason)
│   └── config/
│       └── ServiceAuthAutoConfiguration.java  # Spring Boot auto-configuration
├── src/main/resources/
│   └── META-INF/spring/
│       └── org.springframework.boot.autoconfigure.AutoConfiguration.imports
└── pom.xml
```

#### Outbound Check: `ServiceAuthorizationClient`

Called by the `HttpRoutingPublisher` before every HTTP dispatch:

```java
@Component
public class ServiceAuthorizationClient {

    private final PermitPdpClient pdpClient;
    private final Cache<String, Boolean> decisionCache;

    public boolean isCallPermitted(String sourceService, String targetService, String endpoint) {
        String cacheKey = sourceService + ":" + targetService + ":" + endpoint;
        return decisionCache.get(cacheKey, key ->
            pdpClient.check(sourceService, "invoke", targetService, endpoint)
        );
    }
}
```

The decision cache uses Caffeine with a short TTL (e.g., 30 seconds). Policy changes propagate through OPAL to the PDP within seconds; the cache TTL ensures the application picks up changes promptly while avoiding a PDP call on every event dispatch.

#### Inbound Check: `ServiceAuthorizationFilter`

Applied to all incoming HTTP requests as a Spring servlet filter. Verifies that the calling service is authorized to invoke this endpoint:

```java
@Component
public class ServiceAuthorizationFilter extends OncePerRequestFilter {

    private final PermitPdpClient pdpClient;

    @Value("${spring.application.name}")
    private String thisService;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                     HttpServletResponse response,
                                     FilterChain chain) throws ServletException, IOException {
        String callerService = request.getHeader("X-Source-Service");
        String endpoint = request.getMethod() + " " + request.getRequestURI();

        if (callerService != null && !pdpClient.check(callerService, "invoke", thisService, endpoint)) {
            log.warn("PERMIT DENIED inbound: {} → {} endpoint {}",
                callerService, thisService, endpoint);
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.getWriter().write("{\"error\":\"service_not_authorized\"}");
            return;
        }

        chain.doFilter(request, response);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/actuator") || path.startsWith("/health");
    }
}
```

Health and actuator endpoints are excluded from authorization checks.

#### PDP Client: `PermitPdpClient`

A thin wrapper around the Permit.io PDP's HTTP API. The PDP runs as a sidecar or namespace-level deployment and is reachable at `localhost:7766`:

```java
@Component
public class PermitPdpClient {

    private final RestClient restClient;

    public PermitPdpClient(@Value("${wiom.auth.pdp-url:http://localhost:7766}") String pdpUrl) {
        this.restClient = RestClient.builder().baseUrl(pdpUrl).build();
    }

    public boolean check(String subject, String action, String resourceType, String resourceId) {
        var request = Map.of(
            "user", Map.of("key", subject),
            "action", action,
            "resource", Map.of("type", resourceType, "key", resourceId)
        );

        var response = restClient.post()
            .uri("/allowed")
            .body(request)
            .retrieve()
            .body(AllowedResponse.class);

        return response != null && response.allow();
    }

    record AllowedResponse(boolean allow) {}
}
```

#### Auto-Configuration

The library is auto-configured via Spring Boot's `AutoConfiguration.imports`. Services include it as a Maven dependency and set one property:

```yaml
# application.yml — the only config needed per service
wiom:
  auth:
    pdp-url: http://localhost:7766  # default; override for namespace-level PDP
```

The `ServiceAuthorizationFilter` and `ServiceAuthorizationClient` are created automatically. The `HttpRoutingPublisher` (also from the shared library) injects `ServiceAuthorizationClient` automatically.

#### Fail-Closed Behaviour

If the PDP sidecar is unreachable, the library **fails closed** — all authorization checks return `denied`. This prevents unauthorized calls during PDP outages. An alert fires when PDP health checks fail, prompting ops investigation.

### 6.4 Enforcement Summary

| Layer | What It Enforces | Technology | Bypassable? |
|---|---|---|---|
| **Permit.io (outbound)** | Source service authorized to call target? Checked by `HttpRoutingPublisher` before every dispatch. | `wiom-service-auth` shared library + Permit.io PDP | Only by using raw `RestClient` outside the publisher |
| **Permit.io (inbound)** | Caller authorized to invoke this endpoint? Checked by `ServiceAuthorizationFilter` on every incoming request. | `wiom-service-auth` shared library + Permit.io PDP | Only by removing the shared library from the service |
| **App Mesh (mTLS)** | Traffic is encrypted and mutually authenticated. Caller identity is verified by certificate. | AWS App Mesh (Envoy sidecar) | Not bypassable — all traffic goes through Envoy |
| **RDS Security Groups** | Database is reachable only from the owning service's pods. | AWS Security Groups | Not bypassable — network-level enforcement |

Outbound + inbound authorization via Permit.io provides **double enforcement** at the application layer. App Mesh provides mTLS identity verification at the infrastructure layer. RDS security groups protect databases independently.

---

## 7. Snowflake Audit Trail (via Fivetran)

### 7.1 What Fivetran Syncs

namastack-outbox manages a single table in each service's PostgreSQL:

- **`outbox_records`** — the transactional outbox. Events land here during the business transaction. After the `HttpRoutingPublisher` succeeds, the row is marked with `processed_at` timestamp but remains in the table for audit purposes. Fivetran connects to this table via CDC and syncs it to Snowflake.

The table schema is managed explicitly via Flyway migrations, providing full DDL control for production deployments.

`correlationId`, `causationId`, and all other event fields are carried **inside the `payload` JSON column** — they are fields on the Java record that namastack-outbox serializes automatically via Jackson. Additional metadata columns track processing status and timing.

**namastack-outbox's `outbox_records` table schema:**

| Column | Populated by | Contains |
|---|---|---|
| `id` | namastack-outbox (UUID) | Unique record identifier |
| `payload` | namastack-outbox (Jackson JSON) | Full event including `eventId`, `aggregateType`, `actor`, `correlationId`, `causationId`, all business fields |
| `created_at` | namastack-outbox (auto) | When the event was persisted |
| `processed_at` | namastack-outbox (auto) | When the handler succeeded (NULL if pending) |
| `retry_count` | namastack-outbox (auto) | Number of retry attempts |
| `next_retry_at` | namastack-outbox (auto) | When to retry next (NULL if not retrying) |
| `handler_id` | namastack-outbox (auto) | Which handler processed it |
| `trace_id` | namastack-outbox (context) | Correlation ID from MDC for tracing |

**Why retain processed events:** namastack-outbox marks completed events with `processed_at` but keeps the row in the table. This ensures Fivetran's CDC sync can capture all events at its own pace without timing dependencies — preserving Truth 1 ("every important business change must be recorded"). Unlike deletion-based patterns, there's no risk of losing audit trail data due to CDC lag.

**Table cleanup:** A scheduled job purges rows from `outbox_records` where `processed_at IS NOT NULL` and older than a configurable retention period (e.g., 7 days) — but only after confirming Fivetran has synced them to Snowflake. Snowflake is the permanent audit trail; the PostgreSQL table is the local buffer.

### 7.2 Unified View in Snowflake

Fivetran syncs each service's `event_publication_archive` table to Snowflake. The unified view extracts tracing fields from the JSON payload using semi-structured data functions:

```sql
CREATE VIEW wiom_audit.events AS
SELECT
    id AS event_id,
    event_type,
    serialized_event:eventId::STRING AS domain_event_id,
    serialized_event:aggregateType::STRING AS aggregate_type,
    serialized_event:actor::STRING AS actor,
    serialized_event:correlationId::STRING AS correlation_id,
    serialized_event:causationId::STRING AS causation_id,
    publication_date AS occurred_at,
    serialized_event AS payload
FROM wiom_audit.connection_svc_event_publication_archive
UNION ALL
SELECT
    id, event_type,
    serialized_event:eventId::STRING,
    serialized_event:aggregateType::STRING,
    serialized_event:actor::STRING,
    serialized_event:correlationId::STRING,
    serialized_event:causationId::STRING,
    publication_date, serialized_event
FROM wiom_audit.earnings_svc_event_publication_archive
UNION ALL
SELECT
    id, event_type,
    serialized_event:eventId::STRING,
    serialized_event:aggregateType::STRING,
    serialized_event:actor::STRING,
    serialized_event:correlationId::STRING,
    serialized_event:causationId::STRING,
    publication_date, serialized_event
FROM wiom_audit.quality_svc_event_publication_archive
-- UNION ALL for each additional service
;
```

### 7.3 Sample Audit Data

After the quality penalty scenario, the unified Snowflake view contains:

| event_id | event_type | agg_id | agg_type | actor | service | corr_id | cause_id | time | payload (abbreviated) |
|---|---|---|---|---|---|---|---|---|---|
| E-100 | ConnectionActivated | C-1234 | Connection | system | connection-svc | COR-55 | null | 09:00:00 | {plan:Premium, partner:P-200} |
| E-101 | EarningsRuleApplied | C-1234 | Connection | connection-svc | earnings-svc | COR-55 | E-100 | 09:00:02 | {rate:500, rule:PREM-BASE} |
| E-102 | QualityScoreRecorded | C-1234 | Connection | scheduler | quality-svc | COR-60 | null | 09:15:00 | {score:92, status:healthy} |
| E-103 | QualityScoreRecorded | C-1234 | Connection | scheduler | quality-svc | COR-71 | null | 14:30:00 | {score:68, status:degraded} |
| E-104 | EarningsAdjusted | C-1234 | Connection | quality-svc | earnings-svc | COR-71 | E-103 | 14:30:01 | {old_rate:500, new_rate:350} |
| E-105 | PartnerNotified | C-1234 | Connection | earnings-svc | notification-svc | COR-71 | E-104 | 14:30:02 | {channel:email, partner:P-200} |

Causation chain: E-103 (quality drop) → E-104 (earnings adjusted) → E-105 (partner notified). This mirrors the HTTP call chain: Quality → Earnings → Notification. All three events were persisted by namastack-outbox in their respective service databases. Fivetran synced them to Snowflake.

### 7.4 Key Queries

**Causation Chain (Recursive CTE)** — *"Starting from the partner notification, trace back to the root cause."*

```sql
WITH RECURSIVE chain AS (
    SELECT domain_event_id, event_type, correlation_id, causation_id,
           occurred_at, 0 AS depth
    FROM wiom_audit.events WHERE domain_event_id = 'E-105'
    UNION ALL
    SELECT e.domain_event_id, e.event_type, e.correlation_id, e.causation_id,
           e.occurred_at, c.depth + 1
    FROM wiom_audit.events e
    JOIN chain c ON e.domain_event_id = c.causation_id
)
SELECT * FROM chain ORDER BY depth DESC;
```

Returns: E-103 (root cause, quality-svc) → E-104 (earnings-svc) → E-105 (starting point). All fields are extracted from `serialized_event` JSON by the unified view.

### 7.5 Snowflake Row-Level Security (Truth 11)

Snowflake enforces role-based access to audit data through **row-level security (RLS) policies** and **secure views**. Different roles see different subsets of audit data — the platform controls this, not the query author.

**Role-to-visibility mapping:**

| Role | What they see in Snowflake | Enforcement |
|---|---|---|
| Partner analyst (CSP) | Only events for their own `csp_id` / `partner_id` | RLS policy filters on `payload:cspId` or `payload:partnerId` matching session variable |
| Internal operations | All events across all partners and connections | Full access to `wiom_audit.events` view |
| Finance analyst | All earnings, payment, and compensation events; filtered to financial event types | Secure view restricted to `EarningsCalculated`, `PaymentReceived`, `RefundIssued`, etc. |
| Auditor / compliance | All events, all domains, immutable access | Full read-only access; no delete/update privileges |
| AI Agent (service account) | All events, all domains | Service account with `SELECT` on `wiom_audit.events`; no write access |

**Implementation:**

1. **Snowflake RLS policies** use `current_role()` and session variables (set at login via Snowflake's `CURRENT_SESSION()` context) to filter rows. A partner analyst's session has `partner_id` set; the RLS policy on the audit view automatically filters to matching rows.
2. **Secure views** prevent users from inferring filter predicates or seeing the underlying table structure. The `wiom_audit.events` view is a secure view — partners cannot `DESCRIBE` it to learn about other partners' data.
3. **Role definitions are centralized** in the Identity/Authorization service (Permit.io). Snowflake roles mirror the platform roles. When a role's visibility changes in Permit.io, the corresponding Snowflake role policy is updated.

**Snowflake RLS policy example:**

```sql
CREATE OR REPLACE ROW ACCESS POLICY wiom_audit.partner_rls
AS (partner_id_col STRING) RETURNS BOOLEAN ->
  CASE
    WHEN current_role() IN ('WIOM_OPS', 'WIOM_AUDITOR', 'WIOM_AI_AGENT') THEN TRUE
    WHEN current_role() = 'WIOM_PARTNER' THEN partner_id_col = current_session():partner_id
    ELSE FALSE
  END;

ALTER VIEW wiom_audit.events ADD ROW ACCESS POLICY wiom_audit.partner_rls
  ON (payload:partnerId::STRING);
```

This ensures that a partner querying Snowflake (directly or via BI tools) sees only their own data, while ops, auditors, and the AI Agent see everything.

---

## 8. AI Agent

The AI agent reads three data sources:

- **The Redis routing registry** — to understand the event routing topology (which events route to which services, under what conditions).
- **The Permit.io authorization policies** — to understand the service communication matrix (who is allowed to call whom, at which endpoints).
- **The Snowflake audit trail** — to read the actual event data and trace causation chains.

### 8.1 How It Works

When support asks *"Why did partner P-200 receive ₹350 instead of ₹500?"*, the agent:

1. Queries Snowflake for `EarningsAdjusted` on C-1234. Finds E-104: `old_rate=500, new_rate=350, reason=quality_penalty`.
2. Follows `causation_id` to E-103: `QualityScoreRecorded`, `score=68`, `threshold=70`.
3. Reads the routing registry: confirms that `QualityScoreRecorded` with `status=degraded` routes to `POST /earnings/adjust` on `earnings-svc`.
4. Responds in plain English:

> *"Partner P-200's earnings for connection C-1234 were reduced from ₹500 to ₹350 on March 12 at 14:30. The Quality Service detected a score drop to 68 (below threshold 70), which triggered an automatic call to the Earnings Service per routing rule 'QualityScoreRecorded:degraded → earnings-svc'. The Earnings Service applied the quality penalty and notified the partner by email. No manual override was involved."*

### 8.2 What the AI Agent Has Access To

| Data Source | What It Provides |
|---|---|
| Snowflake unified view | Full event history, causation chains, correlation scopes, entity timelines |
| Redis routing registry | Event routing topology — which events route to which services, under what conditions |
| Permit.io policies + audit log | Authorization topology — which services can call which endpoints. Audit log of every allow/deny decision with timestamps. |
| Glue Schema Registry | Event contract definitions — what fields each event type carries, version history, compatibility rules |

The routing registry, Permit.io policies, and Glue Schema Registry together form a **complete machine-readable system topology**: the routing registry says *what triggers what*, Permit.io says *who is allowed to call whom*, and Glue says *what data flows between them*. The AI agent reads all three to answer questions about system behaviour, authorization failures, and data flow.

### 8.3 Six AI Agent Capabilities

The combination of the three-ID pattern (`eventId`, `correlationId`, `causationId`), the `actor` field, the `aggregateType` field, and the system topology (routing registry + Permit.io + Glue) enables six categories of AI-powered analysis:

#### 1. Natural Language Root-Cause Analysis

Support asks: *"Why did CSP partner X get ₹350 instead of ₹500?"*

The agent traces the `correlationId` chain in Snowflake, reads event payloads, identifies the `QualityScoreRecorded` event that triggered `EarningsAdjusted`, checks the `actor` field to confirm it was automated (`quality-svc`, not a manual override), and responds in plain English. No SQL required. No engineering escalation.

**Data used:** `correlationId` (chain traversal), `causationId` (parent-child), `actor` (who triggered it), event payloads.

#### 2. Anomaly Detection with Causal Context

The agent detects that `QualityScoreRecorded` events for Zone Z-42 spiked 300% this week. Instead of just raising an alert, it traces the causal fan-out across all downstream services using `correlationId` and reports: *"This spike triggered 47 EarningsAdjusted events, 12 support tickets, and 3 ZoneReviewTriggered events. The root cause appears to be infrastructure maintenance on the Z-42 backhaul link."*

**Data used:** `aggregateType` (filter by Zone), `correlationId` (fan-out tracing), event counts and timelines, routing registry (dependency graph).

#### 3. Predictive Impact Analysis

Before a deployment that changes earnings calculation logic, the agent replays historical events from Snowflake through the dependency graph (routing registry) and reports: *"If this rule had been in effect last month, it would have affected 2,300 connections, reduced total partner payouts by ₹180,000, and triggered an estimated 45 additional support contacts. The most affected zones are Z-42 and Z-17."*

**Data used:** Snowflake event history, routing registry (dependency graph), `aggregateType` (group by entity type), event payloads (business data).

#### 4. Missing Event Detection

The agent knows expected event sequences from the routing registry: `ConnectionActivated` should always be followed by `ZoneAssigned` within 5 seconds (same `correlationId`), and `EarningsRuleApplied` within 10 seconds. When it sees a `ConnectionActivated` without a corresponding `ZoneAssigned`, it flags it: *"Connection C-5678 was activated at 09:00 but no zone assignment has been recorded after 30 seconds. The Allocation service may have failed to process the event. Correlation ID: COR-77."*

**Data used:** `correlationId` (expected sequence matching), routing registry (expected event topology), `event_publication` table (stuck events).

#### 5. Cross-Domain Impact Narratives

Ops asks: *"Show me everything that happened because of the infrastructure outage on March 12."* The agent follows `correlationId` chains across all domains, aggregates downstream effects, and builds a narrative: *"The outage affected 142 connections across 3 zones. It triggered 89 QualityScoreUpdated events, 67 EarningsAdjusted events totalling ₹45,000 in reduced payouts, 23 DeviceCheckScheduled events, and 12 partner support contacts."*

**Data used:** `correlationId` (cross-domain chains), `aggregateType` (group by domain), `actor` (distinguish automated vs manual actions), event payloads (business impact numbers).

#### 6. Dispute Resolution Assistance

A partner disputes an earnings calculation. The agent pulls the full causation tree for that connection, checks the `actor` on each event to confirm whether changes were automated or manually overridden, cross-references the earnings rules that were in effect at the time (from event payloads), and produces a structured explanation: *"The earnings for partner P-12 on connection C-1234 were calculated correctly under Rule ER-7. The adjustment was triggered by event E-101 (QualityScoreUpdated, score 68, threshold 70, actor: quality-svc). No manual overrides were applied. The event trail is attached."*

**Data used:** `causationId` (full tree), `actor` (who/what — critical for proving no manual tampering), `aggregateType` (filter by Connection), event payloads (rule details), Glue Schema Registry (schema version at time of event).

### 8.4 Architecture of the AI Agent

The AI agent is a **read-only query layer** alongside Snowflake and operational dashboards:

- **Dependency graph as configuration:** The routing registry IS the system topology. The agent reads the same Redis keys to understand which services produce which events, which services consume them, and the expected event sequences. This is maintained automatically — no separate documentation needed.
- **Snowflake as the data source:** The agent queries audit tables using the three-ID pattern plus `actor` and `aggregateType`. All the data it needs is already there.
- **OpenTelemetry traces as supplementary data:** For operational diagnostics (latency, error rates, service health), the agent queries distributed tracing data. This complements the business event trail.
- **Natural language interface:** Support teams, ops managers, and business users interact through natural language. The agent translates questions into Snowflake queries, interprets results using the dependency graph, and responds with structured explanations.
- **No write access:** The agent is strictly read-only. It queries facts but never creates, modifies, or deletes them.

---

## 9. Observability

### 9.1 Distributed Tracing

- **Micrometer Tracing** with OpenTelemetry bridge provides automatic trace context propagation.
- `traceId` is automatically placed in MDC by Micrometer — the `HttpRoutingPublisher` reads it from MDC and propagates it as the `X-Correlation-Id` HTTP header.
- The `X-Causation-Event-Id` header links each downstream call to the originating event.

### 9.2 Structured Logging

- All services use structured JSON logging with correlation/causation IDs in every log line.
- App Mesh Envoy access logs capture every HTTP call with: source service, target service, latency, HTTP status, and whether the call was allowed or denied.

### 9.3 Metrics

- Standard Spring Boot Actuator metrics: HTTP request latency, error rates, JVM metrics.
- Custom metrics: event publication rate, routing dispatch latency, failed dispatch count.
- App Mesh provides service-to-service traffic metrics: request volume, latency percentiles, error rates, and denied traffic counts.

### 9.4 Alerting

- **Authorization denied alerts:** Permit.io deny decisions trigger alerts — indicates a routing misconfiguration, an unauthorized communication attempt, or a missing policy. Permit.io's audit log provides full context (caller, target, endpoint, policy version).
- **Failed event alerts:** Events stuck in `event_publication` as incomplete trigger alerts after a configurable threshold.
- **Fivetran sync lag alerts:** If Snowflake audit trail falls behind by more than the configured SLA, alerts fire.
- **PDP health alerts:** If the Permit.io PDP sidecar is unreachable, alerts fire. The shared library fails closed (denies all calls) during PDP outages to prevent unauthorized access.

---

## 10. Deployment Architecture

### 10.1 Kubernetes + App Mesh

Services are deployed on **Amazon EKS** (Elastic Kubernetes Service) with AWS App Mesh providing service mesh governance:

- Each service is packaged as a **Docker image** with a Java 21 runtime (Eclipse Temurin).
- Kubernetes **namespaces** isolate services by domain for resource governance and network policies.
- AWS App Mesh with **Envoy sidecar injection** is enabled per namespace. The App Mesh controller automatically injects sidecars into every pod.
- **Horizontal Pod Autoscaler (HPA)** scales based on CPU, memory, and custom metrics.
- Each microservice has a **dedicated Amazon RDS PostgreSQL instance** with Multi-AZ for high availability. RDS security groups restrict inbound access exclusively to the owning service's pod security group.
- **Secrets** managed via AWS Secrets Manager, injected as Kubernetes secrets. Each service's database credentials are scoped to its own instance.
- **Redis** deployed as an Amazon ElastiCache cluster (or Redis-compatible) — shared by all services for routing registry reads.
- **Permit.io PDP** deployed as a sidecar or per-namespace Deployment. OPAL keeps policies synchronized with Permit.io cloud in real-time. Local PDP ensures sub-millisecond authorization checks with no external network dependency on the hot path.
- **CI/CD** via GitHub Actions with trunk-based development, Glue Schema Registry compatibility checks as a build gate.

### 10.2 Infrastructure as Code

All infrastructure is defined in Terraform, organised by layer:

| Layer | Resources |
|---|---|
| Networking | VPC, subnets, security groups (including per-service RDS security groups), NAT gateways |
| Data | Dedicated RDS instances per service, ElastiCache Redis, S3 buckets |
| Service Mesh | App Mesh mesh definition, virtual services, virtual nodes, virtual routers, mTLS configuration |
| Authorization | Permit.io PDP Deployment/DaemonSet manifests, OPAL configuration, PDP health check probes |
| Integration | Glue Schema Registry (registry, schemas, compatibility rules), Fivetran connector configurations, Snowflake external stages |
| Compute | EKS cluster, node groups, Helm charts for service deployments |
| Observability | CloudWatch dashboards, X-Ray/OpenTelemetry configuration, App Mesh access logs, alarm definitions |

### 10.3 AWS and external services inventory

All services required for deployment:

| Category | AWS / external service | Purpose |
|----------|------------------------|---------|
| **Compute** | Amazon EKS | Kubernetes cluster; runs all microservices, Envoy sidecars, Permit.io PDP |
| **Networking** | VPC, subnets, NAT gateways, security groups | Network isolation; per-service RDS security groups; outbound for Fivetran/Glue/Permit.io |
| **API ingress** | AWS API Gateway (REST or HTTP API) | Thin ingress: JWT auth, rate limiting, path → backend routing. Configured from OpenAPI (CLI/script), not Terraform. |
| **Service mesh** | AWS App Mesh | mTLS, Envoy sidecars, virtual nodes/routers, traffic observability |
| **Data – databases** | Amazon RDS (PostgreSQL), one instance per microservice | Connection, Allocation, Quality, Earnings, Payments, Custody, Identity, Notification (and any other domain services). Multi-AZ, Flyway migrations. |
| **Data – routing registry** | Amazon ElastiCache for Redis (or Redis-compatible) | Central HTTP routing registry; shared by all services for event → target URL mapping |
| **Secrets** | AWS Secrets Manager | DB credentials, API keys; injected into EKS as Kubernetes secrets per service |
| **Integration – schemas** | AWS Glue Schema Registry | Runtime event contract validation; schemas registered per event type |
| **Integration – audit** | Fivetran (SaaS) | CDC from each service’s `event_publication_archive` (PostgreSQL) to Snowflake |
| **Analytics / audit** | Snowflake | Append-only audit trail, unified event view, BI, AI Agent queries |
| **Authorization** | Permit.io (SaaS) + PDP sidecar in EKS | Service-to-service authorization; policies synced via OPAL to local PDP |
| **Observability** | CloudWatch, X-Ray/OpenTelemetry, App Mesh access logs | Metrics, traces, alarms, log aggregation |
| **Storage (optional)** | S3 | Log archival, backups, or other object storage if needed |

External (non-AWS): **Permit.io** (policy management, PDP sync), **Fivetran** (CDC), **Snowflake** (data warehouse). All other services above are AWS-managed.

### 10.4 First-time initialization order

To bring the platform up from scratch, provision and configure in this order so dependencies are available before services start:

1. **Networking** — VPC, subnets, security groups (including placeholders for RDS, EKS, NAT). No service can run without network.
2. **Secrets Manager** — Create placeholders or initial secrets for DB credentials (and any API keys). Services and Fivetran will need these later.
3. **RDS (PostgreSQL)** — One instance per microservice. Run Flyway (or initial migration) per service so `event_publication` / `event_publication_archive` and domain tables exist. Security groups: allow only the owning service’s EKS pod security group.
4. **ElastiCache Redis** — Create cluster; ensure EKS nodes can reach it. Populate routing registry (route:* keys) with initial event → target mappings so HttpRoutingPublisher can resolve targets.
5. **Glue Schema Registry** — Create registry; register JSON schemas for all canonical event types so HttpRoutingPublisher can validate before dispatch.
6. **EKS cluster + node groups** — Create cluster; install App Mesh controller and enable sidecar injection for target namespaces; configure OIDC/IRSA if used for AWS API access.
7. **Permit.io** — Configure tenant, define resources and roles, publish policies. Deploy PDP (sidecar or namespace Deployment) in EKS; OPAL syncs policies from Permit.io cloud.
8. **API Gateway** — Create REST API (or HTTP API) from the gateway OpenAPI spec via CLI or `apply-gateway-spec.sh`. Create stage and deploy. Configure JWT authorizer (e.g. Cognito or custom). Do not use Terraform for gateway or backend targets.
9. **Fivetran** — Configure connectors: one per service PostgreSQL, source = `event_publication_archive` (and any other tables). Destination = Snowflake. Ensure Snowflake warehouse and schema exist.
10. **Snowflake** — Create account/warehouse/database/schema; set up Fivetran destination; create unified event view (or dbt model) that unions Fivetran-synced tables.
11. **Deploy microservices** — Build and push images; deploy to EKS (Helm or manifests). Each deployment needs: its RDS endpoint, Redis endpoint, Glue registry name, Permit PDP URL, routing registry populated. Health checks should include DB and Redis connectivity.
12. **Observability** — Enable CloudWatch container insights, X-Ray/OpenTelemetry, App Mesh access logs; create dashboards and alarms (stuck events, PDP health, Fivetran lag, RDS CPU).

After step 11, run smoke tests (e.g. create a connection, trigger an event, confirm routing and Snowflake sync). API Gateway is the only component configured from OpenAPI + script; all other infrastructure is provisioned via Terraform (or your chosen IaC) as in §10.2.

---

## 11. Platform Truth Validation

The following table validates each Platform Truth against the proposed architecture:

| # | Platform Truth | Status | How It Is Satisfied |
|---|---|---|---|
| 1 | Every important business change must be recorded | **Fully Satisfied** | namastack-outbox persists every domain event in the same transaction as the business state change. Every event carries `eventId`, `aggregateType`, `actor`, `correlationId`, `causationId`, and `occurredAt`. Completed events are marked with `processed_at` (not deleted) to guarantee Fivetran CDC captures them. Fivetran syncs `outbox_records` tables to Snowflake. Append-only audit trail in Snowflake provides permanent history with full traceability of who/what triggered each change. |
| 2 | Each domain has exactly one owner of truth | **Fully Satisfied** | Each microservice owns a dedicated RDS PostgreSQL instance. RDS security groups enforce network-level isolation. Permit.io authorization policies prevent unauthorised services from reaching each other's APIs. App Mesh provides mTLS identity verification. |
| 3 | A business fact is decided only once | **Fully Satisfied** | Only the owning domain service can write to its dedicated database and publish authoritative events. Permit.io policies prevent other services from invoking write endpoints (enforced on both outbound and inbound). Corrections are handled via compensating events (new facts), not modifications of originals. |
| 4 | Changes are shared through recorded facts | **Fully Satisfied** | namastack-outbox transactional outbox + HTTP Routing Publisher ensures every domain change is shared as a recorded event and dispatched to consumers via HTTP. |
| 5 | Facts come before views | **Fully Satisfied** | Read projections (projection package) are derived from domain state. APIs serve projections, never allow mutation through them. |
| 6 | What users see is a view, not the system itself | **Fully Satisfied** | API responses and dashboards are projections. The API Gateway and service authorisation layers control what is visible. |
| 7 | The system must always explain itself | **Fully Satisfied** | Every event carries `actor` (who/what triggered the change), `correlationId` (workflow scope), `causationId` (direct parent), and `aggregateType` (entity category). OpenTelemetry distributed tracing, App Mesh access logs, structured JSON logging, Snowflake event history, and the AI Agent (6 capabilities — root-cause analysis, anomaly detection, predictive impact, missing event detection, cross-domain narratives, dispute resolution) provide full explainability. |
| 8 | Recovery must not depend on human memory | **Fully Satisfied** | namastack-outbox automatically retries incomplete events per configurable retry policies. The `outbox_records` table preserves a local event history in each service's Postgres. Snowflake provides the permanent cross-service audit trail. PostgreSQL PITR enables point-in-time state recovery per service. See Section 12 for six failure scenarios and their handling. |
| 9 | Same fact means the same thing everywhere | **Fully Satisfied** | Dual enforcement: Java records enforce event shape at compile time; AWS Glue Schema Registry validates payloads at runtime with strict compatibility modes (BACKWARD/FULL). Shared Maven schema library ensures consistent definitions. Schema version is propagated in HTTP headers. |
| 10 | Cross-domain coordination through shared truth | **Fully Satisfied** | HTTP Routing Registry handles all cross-domain event dispatch. Permit.io enforces the service communication matrix. Saga pattern with compensating events handles multi-domain failure rollback (Section 13). Routing registry defines event-to-service mapping; Permit.io defines authorization; together they form the system topology. |
| 11 | Visibility governed by the platform | **Fully Satisfied** | API Gateway enforces role-based routing. Services apply fine-grained data filtering based on authenticated principal. App Mesh prevents bypass of the gateway. Snowflake row-level security (RLS) policies enforce partner-level data isolation in analytics (Section 7.5). Permit.io centralises role definitions; Snowflake roles mirror platform roles. |

---

## 12. Recovery and Replay (Truth 8)

namastack-outbox handles recovery for all common failure scenarios automatically with configurable retry policies. No custom replay infrastructure is needed.

### 12.1 Failure Scenarios and How They Are Handled

#### Scenario 1: Target service is down during dispatch

The `HttpRoutingPublisher` attempts to call the target service and gets a connection error or timeout.

| Step | What happens |
|---|---|
| Business transaction | Committed. Business state AND event are in Postgres. |
| `outbox_records` row | Stays as **incomplete** (`processed_at = NULL`). |
| namastack-outbox behaviour | Automatically re-triggers `HttpRoutingPublisher` for all incomplete events based on configured retry policy (exponential backoff, fixed delay, etc.). No restart required. |
| Outcome | Fully automatic. No human intervention. Event is dispatched when the target recovers. |

#### Scenario 2: Service crashes mid-transaction

The JVM crashes after writing to the business table but before the transaction commits.

| Step | What happens |
|---|---|
| Database transaction | **Rolls back** automatically by PostgreSQL. Both the business state change and the `event_publication` row are undone. |
| State | Consistent — as if the operation never happened. |
| Outcome | No orphaned events. No partial state. User retries the operation, which succeeds as a fresh transaction. |

#### Scenario 3: Service restarts with incomplete events in the outbox

The service had events mid-dispatch when it was shut down (e.g., deployment, pod eviction).

| Step | What happens |
|---|---|
| On startup | namastack-outbox scans `outbox_records` for rows with `processed_at = NULL`. |
| Behaviour | Re-triggers `HttpRoutingPublisher` for each incomplete event. |
| Outcome | All pending events are dispatched automatically on startup. Zero data loss. |

#### Scenario 4: HttpRoutingPublisher succeeds for some targets, fails for others

A routing rule dispatches to both `earnings-svc` (required) and `notification-svc` (optional). Earnings succeeds but Notification fails.

| Step | What happens |
|---|---|
| Required target failure | Exception propagates → namastack-outbox keeps event incomplete → retried per configured policy. Both targets will be attempted again. |
| Optional target failure | Logged as a warning. Does not block the flow. Required target's success is preserved. |
| Outcome | The `required` flag in the routing registry controls retry behaviour per target. |

#### Scenario 5: Cascading chain breaks partway through

Quality → Earnings → Notification. Earnings processed the event and published `EarningsAdjusted`. But Notification Service is down when Earnings tries to dispatch.

| Step | What happens |
|---|---|
| Quality Service | `QualityScoreRecorded` dispatched and archived. Done. |
| Earnings Service | Business state updated. `EarningsAdjusted` persisted in `outbox_records`. HTTP dispatch to Notification fails. Event stays incomplete. |
| Notification Service | Has not received anything yet. |
| On retry cycle | namastack-outbox retries `EarningsAdjusted` dispatch → HTTP call to Notification succeeds → event marked processed. |
| Outcome | Each hop is independently consistent. No distributed transaction. namastack-outbox retries at each hop independently. |

#### Scenario 6: Database corruption in a downstream service (rare)

Earnings Service's PostgreSQL suffers data corruption or accidental data loss.

| Step | Recovery option |
|---|---|
| **Primary: PostgreSQL PITR** | Restore the RDS instance to a point-in-time before the corruption. RDS Multi-AZ with automated backups and WAL archiving supports this. This is the standard recovery path. |
| **Secondary: Replay from Snowflake** | If PITR is insufficient, all events that Earnings Service ever received exist in Snowflake (synced from the sending services' `event_publication_archive` tables). An ops script reads the relevant events from Snowflake and re-dispatches them as HTTP calls to Earnings Service. This is a disaster recovery runbook, not an automated process. |
| **Tertiary: Replay from sending services' archive** | The `event_publication_archive` tables in Quality Service, Connection Service, etc. contain every event they ever published. These can be queried directly and re-dispatched if Snowflake is also unavailable (extremely unlikely). |

### 12.2 Recovery Data Sources (Summary)

| Source | What it provides | Retention | When to use |
|---|---|---|---|
| `outbox_records` (with `processed_at = NULL`) | Incomplete events awaiting dispatch | Until processed | Automatic — namastack-outbox retries per policy |
| `outbox_records` (with `processed_at != NULL`) | All completed events published by this service | Configurable (e.g., 7 days) | Immediate local queries, short-term replay source |
| Snowflake (via Fivetran CDC) | All events from all services, unified view | Permanent | Long-term audit trail, cross-service replay, AI Agent queries |
| PostgreSQL PITR (per service) | Full database state at any point in time | RDS backup retention (e.g., 35 days) | Database corruption recovery |

### 12.3 What namastack-outbox Handles vs. What Requires Ops Intervention

| Scenario | Handled by | Human intervention needed? |
|---|---|---|
| Target service down (transient) | namastack-outbox automatic retry per configured policy | **No** |
| Service crash mid-transaction | PostgreSQL rollback | **No** |
| Service restart with pending events | namastack-outbox continuous polling for incomplete events | **No** |
| Optional target failure | Logged, not retried | **No** (monitor logs) |
| Required target repeatedly failing | namastack-outbox retries with exponential backoff; alerts fire for stuck events | **Review** — investigate why target is persistently down |
| Database corruption (downstream) | PostgreSQL PITR restore | **Yes** — ops triggers RDS restore |
| Database corruption beyond PITR window | Replay from Snowflake | **Yes** — ops runs replay script |

---

## 13. Cross-Domain Coordination Patterns (Truth 10)

Multi-domain operations — where a single business action triggers state changes across several services — are coordinated through the **saga pattern** using event choreography. There is no orchestrator service and no distributed transactions.

### 13.1 How Sagas Work in This Architecture

When a business operation spans multiple domains (e.g., activating a connection requires allocation, earnings setup, and notification), the saga unfolds as a chain of events:

1. **Connection Service** receives an API call, transitions to ACTIVE, publishes `ConnectionActivated`.
2. **Allocation Service** receives `ConnectionActivated` via the routing registry, assigns a zone, publishes `ZoneAssigned`.
3. **Earnings Service** receives `ConnectionActivated` via the routing registry, applies the earnings rule, publishes `EarningsRuleApplied`.
4. **Notification Service** receives `EarningsRuleApplied` via the routing registry, sends a welcome notification, publishes `PartnerNotified`.

Each service reacts independently to the events it receives. Each step is persisted atomically by namastack-outbox in the service's own database. Every step is recorded in Snowflake, making the entire saga auditable.

### 13.2 Compensating Events for Failure Rollback

If any step in a saga fails in a way that requires rollback of already-committed upstream state, the **failing service publishes a compensating event** — a new fact that reverses the effect of a previous fact.

**Example: Allocation fails after connection was activated**

1. Connection Service publishes `ConnectionActivated`. Committed.
2. Allocation Service tries to assign a zone but no capacity is available. It publishes `AllocationFailed` with `reason: "no_capacity"`.
3. Connection Service receives `AllocationFailed`, transitions the connection back to a pending or suspended state, publishes `ConnectionSuspended` with `reason: "allocation_failed"`.

**Key rules for compensating events:**

- A compensating event is a **new fact**, not a deletion or modification of the original event. The original `ConnectionActivated` remains in the audit trail. The `ConnectionSuspended` is a subsequent correction.
- Compensating events carry the same `correlationId` as the original saga, linking the entire chain (happy path + rollback) together for tracing.
- The `causationId` on the compensating event points to the failure event (e.g., `AllocationFailed`), preserving the causal chain.
- Compensating events are defined in the routing registry like any other event — the routing rules determine which services react to rollback events.

### 13.3 Saga Audit Trail in Snowflake

Because every step (success and failure) is a domain event persisted by namastack-outbox and synced to Snowflake, the AI Agent can reconstruct the full saga — including which step failed and what compensating actions were taken:

```sql
SELECT domain_event_id, event_type, actor, correlation_id, causation_id, occurred_at
FROM wiom_audit.events
WHERE correlation_id = 'COR-88'
ORDER BY occurred_at;
```

Returns:

| event_id | event_type | actor | causation_id | time |
|---|---|---|---|---|
| E-200 | ConnectionActivated | system | null | 09:00:00 |
| E-201 | AllocationFailed | allocation-svc | E-200 | 09:00:02 |
| E-202 | ConnectionSuspended | allocation-svc | E-201 | 09:00:03 |

The AI Agent reads this chain and explains: *"Connection C-5678 was activated at 09:00 but zone allocation failed due to no capacity in Zone Z-42. The connection was automatically suspended at 09:00:03. No manual intervention was applied."*

### 13.4 What This Eliminates

- **Distributed transactions (two-phase commit)** — replaced by event-based sagas with compensating events.
- **Orchestrator services** — no central coordinator; each service reacts independently to the events it receives.
- **Hidden partial states** — every intermediate step is a recorded fact; failures are explicit events, not silent timeouts.

---

## 14. Explicit Compromises and Trade-Offs

### 14.1 Synchronous HTTP Dispatch (vs. Async Message Bus)

**Compromise:** All inter-service event dispatch is synchronous HTTP. If a target service is down, the dispatch fails and the event is retried later by namastack-outbox per configured retry policy. During the retry window, downstream services do not receive the event.

**Mitigation:** namastack-outbox marks the event as incomplete and retries based on configurable policies (exponential backoff, fixed delay, linear, or jittered). Required vs. optional targets are distinguished in the routing registry — optional target failures are logged but do not block the flow. App Mesh + Resilience4j provide circuit breaking and timeout policies. The trade-off eliminates an entire category of distributed systems complexity (message ordering, consumer groups, partition rebalancing, exactly-once delivery).

### 14.2 Cascading Call Chains

**Compromise:** The HTTP routing pattern can create cascading call chains (Quality → Earnings → Notification). If the chain is deep, a failure partway through leaves some services updated and others not.

**Mitigation:** Each service's state change is independently persisted with its own namastack-outbox entry. If Notification Service is down when Earnings Service tries to dispatch, the Earnings Service's `EarningsAdjusted` event is already committed. The `PartnerNotified` dispatch will be retried. There is no distributed transaction — each hop is independently consistent. The routing registry's `required` flag controls whether a failure should block or be logged.

### 14.3 App Mesh + Permit.io PDP Sidecar Overhead (Truths 2, 10)

**Compromise:** Each pod runs two sidecar-level processes: an Envoy sidecar (App Mesh, ~50–100 MB) and a Permit.io PDP (OPA-based, ~30–50 MB). Total sidecar memory overhead is ~80–150 MB per pod.

**Mitigation:** The combined overhead is still modest relative to the Java application's own memory footprint (~512 MB–1 GB). App Mesh handles mTLS and observability at the network layer; Permit.io handles authorization at the application layer. Each serves a distinct, non-overlapping purpose. The PDP can alternatively be deployed as a per-namespace Deployment (one PDP per namespace) rather than per-pod to reduce overhead, at the cost of a network hop for authorization checks.

### 14.4 Permit.io as Application-Level Enforcement (Trust 10)

**Compromise:** Authorization is enforced at the application layer (via the shared `wiom-service-auth` library), not at the network layer. If a developer bypasses the `HttpRoutingPublisher` and makes a direct `RestClient` call, the outbound Permit.io check is skipped.

**Mitigation:** The inbound `ServiceAuthorizationFilter` on the receiving service independently checks every incoming request against Permit.io — catching unauthorized calls regardless of how they were made. Both outbound and inbound checks use the same Permit.io policies, providing double enforcement. The shared library is a mandatory dependency for all services (enforced by CI/CD build checks). App Mesh mTLS ensures the caller's identity is authentic.

### 14.5 Dedicated Database Cost (Truth 2)

**Compromise:** Running a dedicated RDS instance per service increases infrastructure cost compared to a shared cluster model.

**Mitigation:** Each instance can be right-sized independently. Low-traffic services use smaller instance classes (e.g., `db.t4g.medium`) while high-throughput services scale independently. Reserved Instances or Savings Plans reduce the cost delta. The isolation benefit eliminates blast-radius risk entirely.

### 14.6 Fivetran Audit Latency (Truth 7)

**Compromise:** The Snowflake audit trail has a near-real-time latency (1–5 minutes) via Fivetran CDC. For true real-time explainability, operators must use the distributed tracing system and structured logs.

**Mitigation:** Snowflake serves as the durable long-term audit trail. Real-time operational debugging uses OpenTelemetry traces and structured logs. The `event_publication_archive` table in each service's Postgres provides a local event history for immediate queries. Between the three (distributed traces for real-time, Postgres archive for recent history, Snowflake for permanent record), the system can always explain itself.

### 14.7 Archive Table Growth (Truth 1)

**Compromise:** Using `completion-mode: archive` means completed events accumulate in `event_publication_archive` in each service's PostgreSQL. Over time, this table grows and consumes disk space.

**Mitigation:** A scheduled cleanup job purges archive rows older than a configurable retention period (e.g., 7 days). The purge runs only after confirming that Fivetran has synced the rows to Snowflake (verified by comparing the latest `publication_date` in Snowflake against the oldest row in the archive). This guarantees no event is lost while keeping the Postgres archive lean. The trade-off is a small amount of additional disk usage (days of events, not months) in exchange for eliminating the timing dependency that `delete` mode would create.

### 14.8 Redis as Single Point for Routing

**Compromise:** The routing registry lives in Redis. If Redis is unavailable, the in-memory `ConcurrentHashMap` cache serves routing decisions. However, route updates will not propagate until Redis recovers.

**Mitigation:** The local cache is populated on startup and updated via pub/sub. A Redis outage does not stop routing — it only stops hot-reloading of route changes. ElastiCache Multi-AZ provides high availability. Route changes are infrequent (deployment-time, not runtime), so a brief Redis outage has no practical impact on steady-state operations.

### 14.9 Schema Evolution Rigidity (Truth 9)

**Compromise:** Strict schema compatibility in Glue Registry means breaking changes cannot be made to existing event types. This may slow down domain evolution when a fundamental change to an event structure is needed.

**Mitigation:** Breaking changes are handled by introducing a new event type (e.g., `ConnectionActivatedV2`) and running both versions in parallel during migration. This preserves backward compatibility and ensures no consumer silently misinterprets a changed schema. Non-breaking additions (new optional fields) are handled via BACKWARD compatibility mode without requiring a new event type. The dual enforcement (compile-time Java records + runtime Glue validation) catches incompatibilities at both build time and dispatch time.

---

## 15. Summary

The proposed architecture fully satisfies all eleven WIOM Platform Truths with nine clearly documented and mitigated compromises. The design eliminates the message bus (EventBridge/Kafka) entirely, replacing it with **namastack-outbox's** transactional outbox pattern and a **custom HTTP Routing Publisher** backed by a **Redis routing registry** and authorized by **Permit.io**. Every domain event carries six metadata fields (`eventId`, `aggregateType`, `actor`, `correlationId`, `causationId`, `occurredAt`) that enable full auditability, actor tracking, and AI-powered analysis across all six agent capabilities.

**The developer experience:** Call `outbox.schedule(new SomethingHappened(...))`. Everything else is automatic. The outbox is handled by namastack-outbox. The routing is handled by the registry. The HTTP calls are handled by the publisher. The audit trail is handled by Fivetran and Snowflake. The correlation and causation IDs are handled by Micrometer and HTTP headers. The developer writes business logic and domain events. Nothing else.

**The infrastructure:** PostgreSQL (per service, dedicated RDS), Redis (routing registry), Permit.io (service-to-service authorization with local PDP), AWS Glue Schema Registry (runtime contract governance), Fivetran (managed SaaS), Snowflake, App Mesh (mTLS + observability). No Kafka. No EventBridge. No message bus. No outbox relay. No custom infrastructure. The hardest distributed systems problems — message ordering, exactly-once delivery, consumer group rebalancing — are eliminated because services communicate via synchronous HTTP with automatic retry via namastack-outbox.

**The technology choices** (Spring Boot 3.x, namastack-outbox, PostgreSQL with dedicated RDS instances, Redis, Permit.io, AWS Glue Schema Registry, Fivetran, Snowflake, and AWS App Mesh) are mainstream, well-supported, and proven. Permit.io enforces service-to-service authorization at the application level. App Mesh provides mTLS encryption and traffic observability at the infrastructure level. Glue Schema Registry enforces event contracts at runtime. Dedicated databases eliminate blast-radius risk. The routing registry, Permit.io policies, and Glue schemas together form a complete, machine-readable system topology.

The architecture is designed to scale incrementally: services can be split further as domains grow, the routing registry supports hot-reloading of new routes without redeployment, Snowflake compute scales independently of storage, and each RDS instance can be right-sized independently.

---

*End of Document*
