# Wiom Platform — Scaffold Code v2.1

**Stack:** Java 21 + Spring Boot 3.x + namastack-outbox + PostgreSQL + Redis + Permit.io + Glue
**Source:** Engineering Scaffold v2.17 + CEF v2.0 + CLAUDE.md v2.0
**Status:** Shared libraries — clone wiom-service-template for each new service

## Modules

| Module | Purpose | Source |
|---|---|---|
| **wiom-event-framework** | Core event infrastructure | CEF v2.0 §1-§10 |
| **wiom-service-auth** | Permit.io + Correlation filters | CEF v2.0 §5, §9 |
| **wiom-service-template** | Template service to clone per service | Scaffold v2.17 §1.1-§1.7 |

## File → Source Traceability

### wiom-event-framework

| File | CEF Section | CLAUDE.md Rule |
|---|---|---|
| `DomainEvent.java` | ESR §1 envelope | Rule 4 (14-field interface) |
| `ReplayModeContext.java` | CEF §3.2 | — |
| `ReplayAwareOutbox.java` | CEF §3.3 | Rule 9 (only outbox allowed) |
| `ProcessedEvent.java` | CEF §4.2 (6-column schema) | Rule 5 (idempotency) |
| `ProcessedEventId.java` | CEF §4.2 (composite PK) | — |
| `ProcessedEventRepository.java` | CEF §4 + §1 (watermark) | — |
| `EventOrderingBuffer.java` | CEF §1 (3 cases) | — |
| `PrecedenceResolver.java` | CEF §2 (tie-break rules) | — |
| `OrderedDispatchCoordinator.java` | CEF Two-Sided Model (consumer) | — |
| `HttpRoutingPublisher.java` | CEF Two-Sided Model (producer) | — |
| `WiomOutboxContextProvider.java` | CEF §9 (async context bridge) | — |
| `BufferResult.java` | CEF §1.3 (result enum) | — |

### wiom-service-auth

| File | CEF Section | CLAUDE.md Rule |
|---|---|---|
| `ServiceAuthorizationFilter.java` | CEF §5.1 (Permit.io PDP) | Rule 6 (auth on every handler) |
| `CorrelationFilter.java` | CEF §9 (MDC population) | Correlation vs Trace rule |
| `PermitIoClient.java` | CEF §5.1 (PDP client) | — |

### wiom-service-template

| File | Source |
|---|---|
| `JacksonConfig.java` | CEF §8 + CLAUDE.md Rule 2 (snake_case safety net) |
| `OverridableClock.java` | CLAUDE.md Testability Surface #3 |
| `EventController.java` | CEF §5.1 + Scaffold §1.7 (template) |
| `IngressController.java` | CEF §5.3-§5.4 (template) |
| `ReadController.java` | CLAUDE.md Rule 3 + §6B (template) |
| `application.yml` | Scaffold §1.3 (namastack + Permit.io + Glue) |
| `V1__create_audit_function.sql` | CEF §6.2 (trigger function) |
| `V2__create_domain_tables.sql` | Template — replace per service |
| `V3__create_audit_tables.sql` | CEF §6.2 (service audit_log) |
| `V4__create_processed_events.sql` | CEF §4.2 (6-column schema) |
| `V5__create_indexes.sql` | Performance — service-specific |
| `SnakeCaseTest.java` | CLAUDE.md contract test |
| `NoDirectOutboxInjectionTest.java` | CLAUDE.md Rule 9 enforcement |
| `BaseIntegrationTest.java` | Testcontainers + Flyway |

## How to Use

1. Clone `wiom-service-template` for your service
2. Rename `template` → your service name throughout
3. Replace V2 migration with your domain tables from build spec §3
4. Replace V3 audit table name (`template_audit_log` → `{service}_audit_log`)
5. Add relationship-context column if CEF §6.3 requires it (csp_id / zone_id)
6. Implement EventController handlers from build spec §5
7. Implement IngressController handlers from build spec §6 (if CEF §11 = YES)
8. Implement ReadController endpoints from build spec §6B
9. Load CEF v2.0 + CLAUDE.md v2.0 + your build spec into agent context
10. Run contract tests on every build
