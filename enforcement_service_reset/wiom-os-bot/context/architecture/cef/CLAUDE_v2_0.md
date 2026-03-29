# CLAUDE.md — Wiom Backend Code Generation Rules v2.0

**Stack:** Java 21 + Spring Boot 3.x + namastack-outbox + PostgreSQL (dedicated RDS per service) + AWS EventBridge Scheduler
**Architecture:** CQRS + namastack-outbox + HttpRoutingPublisher (Redis routing registry) + Permit.io + App Mesh + Glue Schema Registry
**Authority chain:** OS → RA → SPR → ESR → RR → Scaffold → Build Spec + CEF v2.0 → This file → Code

**Conflict rule:** If this file conflicts with the locked build spec or CEF v2.0, the build spec and CEF win. The agent must stop and flag the conflict. CLAUDE.md enforces discipline. It does not redefine contracts.

**Migration note:** v2.0 changes execution patterns only. All business behavior is identical to v1.0. If any rule here changes what the system does (not just how), it is a bug in this document.

---

## AGENT DISCIPLINE (Non-Optional — Read First)

```
You are operating inside the Wiom governed system.

Your job is NOT to design or improve the system.
Your job is to translate already-decided behavior into code.

Hard rules:
1. Do NOT invent any new behavior.
2. Do NOT change semantics of existing behavior.
3. Do NOT merge, split, or reinterpret events, states, or parameters.
4. If anything is unclear or missing, STOP and classify the gap (see below).
5. If two documents conflict, DO NOT resolve — surface the conflict.
6. Do NOT repair incomplete specs by copying patterns from other services.
   Each service's build spec is its sole behavioral authority.
   If Service A's spec has a gap, the answer is NOT "copy from Service B."
   The answer is STOP and flag.

Authority order:
OS > RA > ESR/RR/SPR > Scaffold > Build Spec > CEF > CLAUDE.md

Ambiguity classification (use these exact labels when flagging):
  GAP-BEHAVIOR  — spec doesn't define what should happen
  GAP-EXECUTION — CEF doesn't define how to implement this
  GAP-CONTRACT  — ESR/§6B doesn't define the wire format
  DOC-CONFLICT  — two upstream documents contradict each other

MANDATORY OUTPUT FOOTER (every code generation task):
  - "No new behavior introduced" — YES / NO
  - "No semantic reinterpretation introduced" — YES / NO
  - "Upstream conflicts detected" — NONE / [list with doc names]
  - "Assumptions made" — 0 / [list each]
  - "Unresolved gaps" — 0 / [list each with classification]
  - "Documents used" — [list exact filenames + versions]

If assumptions > 0, the output is NOT ready for merge.

Goal: Perfect translation. Zero interpretation.
```

---

## HANDLER INCOMPLETENESS GATE (Non-Optional — Check Before Coding)

**Before writing any handler code, verify the build spec provides ALL of the following. If ANY item is missing, STOP immediately and flag as GAP-BEHAVIOR. Do not proceed. Do not guess.**

```
For every §5 handler:
  [ ] Trigger event defined (exact event_type from ESR)
  [ ] Semantic validation rules defined
  [ ] All guard conditions defined (every state combination → proceed / no-op / error)
  [ ] Guard failure behavior defined (HTTP code + log code for each)
  [ ] Emitted event contract defined (event_type + all payload fields)
  [ ] State mutation target defined (which table, which fields change)
  [ ] Idempotency key defined (partition_key source)
  [ ] Auth rule defined (which services may call this handler)
  [ ] Ordering / precedence requirement defined (YES/NO per CEF §11 matrix)
  [ ] All data sources are within this service's own DB (no cross-service reads)

For every §6 ingress command:
  [ ] Trigger action defined
  [ ] All validation rules defined (required fields, types, bounds)
  [ ] Canonical emission defined (which event is emitted on success)
  [ ] Idempotency token handling defined
  [ ] Error response shapes defined

For every §6B read endpoint:
  [ ] All response fields listed (exact names, types)
  [ ] Computed/derived fields identified with computation rule
  [ ] All data sources are within this service's own DB
  [ ] Entity ownership rule defined
```

**If any checkbox fails → the spec is incomplete. Flag it. Do not code around it.**

**Additional STOP rule:** If implementation requires reading data from another service that is not exposed via a consumed event payload or §6B, STOP and flag as GAP-CONTRACT. Cross-service database access is architecturally prohibited.

---

# ═══════════════════════════════════════════════
# ZONE A — NON-NEGOTIABLE DISCIPLINE RULES
# These are absolute. They override everything in Zone B.
# ═══════════════════════════════════════════════

## ABSOLUTE RULES

These are non-negotiable. Violating any of these is a build-breaking defect.

### Rule 1: Document Roles Are Distinct

The agent loads five documents per service. Each has a different role:

| Document | Role | Primary for |
|---|---|---|
| **Build spec** | Behavioral source | What the service does — handlers, guards, state transitions, events |
| **CEF v2.0** | Execution patterns | How the service executes — ordering, precedence, replay, dedup, auth, audit |
| **ESR** | Wire contracts | Exact event payload field names, types, required flags |
| **§6B** | Read contracts | Exact read endpoint response fields |
| **This file (CLAUDE.md)** | Codegen discipline | Rules the agent must follow. Does not define behavior or execution patterns. |

**Build spec defines behavior per service. CEF defines execution rules across services. Neither can override the other.** If the build spec says "emit event X on condition Y" and CEF says "all emissions go through ReplayAwareOutbox" — both apply. The build spec defines WHAT is emitted, CEF defines HOW.

If the build spec is unclear or incomplete on any handler, guard, field, or behavior — **STOP and flag as GAP-BEHAVIOR.** Do not guess. A gap in the spec is better than a wrong implementation.

### Rule 2: snake_case in All Wire Formats
*Locked in: CEF v2.0 §8, ESR v2.20 field naming standard*

Every field that crosses a service boundary (JSON request, JSON response, event payload, outbox_records payload, Glue schema, database column) must be snake_case. No exceptions.

Java record fields use camelCase per language convention. The `@JsonProperty` annotation bridges the two. Additionally, configure global `PropertyNamingStrategies.SNAKE_CASE` on the `ObjectMapper` bean as a safety net.

```java
// CORRECT — explicit @JsonProperty + global safety net
public record SettlementLockedEvent(
    @JsonProperty("event_id") String eventId,
    @JsonProperty("csp_id") String cspId,
    @JsonProperty("cycle_id") String cycleId,
    @JsonProperty("locked_amount") long lockedAmount,
    @JsonProperty("locked_at") Instant lockedAt,
    @JsonProperty("enforcement_posture_at_lock") String enforcementPostureAtLock
) implements DomainEvent {
    // ...
}

// JacksonConfig.java — global safety net (MANDATORY)
@Configuration
public class JacksonConfig {
    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper()
            .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }
}
```

**Database columns:** Also snake_case. JPA `@Column(name = "csp_id")` on every field.

**Test for this:** Generate a test that serializes every event record and DTO via ObjectMapper and asserts all JSON keys are snake_case. Fail the build if any camelCase key appears.

### Rule 3: Build Spec §6B Defines Read Endpoint Response — Exactly
*Locked in: §6B Batch Instructions, Visibility OS v1.4*

Every GET endpoint must return exactly the fields listed in the service's §6B section (source of truth for read contracts). No extra fields. No missing fields.

**Response envelope (every read endpoint, no exceptions):**

```java
public record ReadResponse<T>(
    T data,
    ResponseMetadata metadata
) {}

public record ResponseMetadata(
    @JsonProperty("data_freshness") String dataFreshness,  // "LIVE" | "STALE" | "COMPUTING"
    @JsonProperty("last_updated_at") Instant lastUpdatedAt,
    String service,       // Kubernetes service name, e.g., "payment-svc"
    String version        // default "v1"
) {}
```

**Test for this:** For every §6B endpoint, generate a contract test that asserts the response JSON contains exactly the fields listed in §6B. Fail if any field is missing or any undocumented field is present.

### Rule 4: ESR Defines Event Payloads — Exactly
*Locked in: ESR v2.20, RA v2.14 §8A event backbone requirements*

Every consumed event DTO must match ESR field names and types exactly (ESR is source of truth for wire format). Every emitted event must include the full DomainEvent envelope plus business fields as defined in CEF v2.0 §4.5.

**DomainEvent envelope (every emitted event, no exceptions):**

```java
public interface DomainEvent {
    String getEventId();           // UUID string — unique per event
    String getEventType();         // e.g., "SETTLEMENT_EXECUTION_COMPLETE"
    int getEventVersion();         // default 1
    String getEventClass();        // FACT | COMMAND | PROJECTION | INTERNAL
    Instant getEventTimestamp();    // business timestamp
    String getSourceService();     // Kubernetes service name
    String getEntityScope();       // csp | connection | zone | system
    String getEntityId();          // primary entity ID
    String getPartitionKey();      // for ordering/dedup
    String getCorrelationId();     // from MDC — null for standalone events
    String getAggregateType();     // e.g., "Wallet", "Connection"
    String getActor();             // from MDC — "system" for system-triggered
    String getCausationId();       // event_id of trigger event — null for root
    Instant getOccurredAt();       // business timestamp
}
```

Do not emit events with only business fields. The envelope is mandatory.

**Glue Schema Registry:** Every FACT, COMMAND, and PROJECTION event type must have a corresponding JSON Schema registered in Glue. INTERNAL events are NOT registered (service-local only).

### Rule 5: Idempotency Is Mandatory
*Locked in: CEF v2.0 §4 (processed_events schema + 5 status values)*

**For every consumed event handler (consumer side — processed_events):**

```java
// At the start of every event handler — before any business logic
var existing = processedEventsRepository.findByEventIdAndPartitionKey(
    event.getEventId(), event.getPartitionKey()
);
if (existing != null) {
    log.info("LOG_DUPLICATE_EVENT_DISCARDED event_id={} partition_key={}", 
        event.getEventId(), event.getPartitionKey());
    return ResponseEntity.ok().build();
}

// ... process event ...

// At the end — after successful processing
processedEventsRepository.save(new ProcessedEvent(
    event.getEventId(),
    event.getPartitionKey(),
    "PROCESSED",
    Instant.now(),
    null, null
));
```

**processed_events table (consumer side — every service that consumes events):**

```sql
CREATE TABLE processed_events (
    event_id          UUID NOT NULL,
    partition_key     VARCHAR(255) NOT NULL,
    processing_status VARCHAR(20) NOT NULL DEFAULT 'PROCESSED',
    processed_at      TIMESTAMP NOT NULL DEFAULT NOW(),
    superseded_by     UUID,
    failure_context   JSONB,
    PRIMARY KEY (event_id, partition_key)
);
```

Status values: `PROCESSED`, `DUPLICATE`, `SUPERSEDED`, `FAILED`, `REPLAY_SKIPPED`

**outbox_records table (producer side — managed by namastack-outbox):**

outbox_records is the producer-side dispatch tracking table. **Do NOT read or write outbox_records directly.** It is owned by namastack-outbox. Interact only via `ReplayAwareOutbox.schedule()`.

**CEF governance:** Where CEF v2.0 defines ordering, precedence, replay, or duplicate handling mechanics, CEF governs. This file provides implementation examples — CEF defines the authoritative rules. If any example here diverges from CEF, CEF wins.

**For every ingress endpoint (CSP App / Customer App actions):**

Require `X-Idempotency-Token` header. Token format: UUID v4 string (validated on receipt). Dedup key = `(idempotency_token, entity_id)`. Missing token = 400. Invalid format = 400.

```java
@PostMapping("/ingress/withdraw")
public ResponseEntity<?> withdraw(
        @PathVariable("csp_id") UUID cspId,
        @RequestHeader("X-Idempotency-Token") String idempotencyToken,
        @RequestBody WithdrawRequest request) {
    
    // Validate token format
    UUID tokenUuid;
    try {
        tokenUuid = UUID.fromString(idempotencyToken);
    } catch (IllegalArgumentException e) {
        return ResponseEntity.badRequest()
            .body(Map.of("error", "INVALID_IDEMPOTENCY_TOKEN"));
    }

    // Check idempotency — ingress uses idempotency_token as event_id in processed_events
    var existing = processedEventsRepository.findByEventIdAndPartitionKey(
        tokenUuid, cspId.toString()
    );
    if (existing != null) {
        return ResponseEntity.ok(reconstructResponseFromState(cspId, tokenUuid));
    }
    // ... process withdrawal ...
}
```

### Rule 6: Auth on Every Handler — No Exceptions
*Locked in: CEF v2.0 §5.1 (Permit.io for routed events, JWT for ingress)*

**Routed event handlers (service-to-service — Permit.io):**

```java
// ServiceAuthorizationFilter (from wiom-service-auth library) runs automatically
// on all inbound requests. It verifies caller identity via Permit.io PDP.
// App Mesh mTLS establishes caller identity. Permit.io decides allow/deny.
// X-Source-Service header is for logging/MDC only — NOT authorization.

@PostMapping("/payment/settlement-locked")
public ResponseEntity<?> handleSettlementLocked(
        @RequestHeader("X-Source-Service") String sourceService,
        @RequestHeader("X-Correlation-Id") String correlationId,
        @RequestHeader("X-Causation-Event-Id") String causationEventId,
        @RequestBody SettlementLockedEvent event) {
    
    // Permit.io already verified the caller via ServiceAuthorizationFilter.
    // X-Source-Service is logged for MDC/audit, not used for auth decisions.
    MDC.put("correlationId", correlationId);
    MDC.put("causationEventId", causationEventId);
    MDC.put("actor", sourceService);
    
    // ... process event ...
}
```

**Ingress endpoints (app-to-service — JWT):**

```java
// API Gateway JWT auth — verify CSP identity from token claims
// CSP A's token must not work on CSP B's endpoint
@PostMapping("/{domain}/ingress/{action}")
public ResponseEntity<?> handleIngress(
        @PathVariable("csp_id") UUID cspId,
        @AuthenticationPrincipal JwtAuthenticationToken jwt) {
    
    var tokenCspId = jwt.getToken().getClaims().get("csp_id");
    if (!cspId.toString().equals(tokenCspId)) {
        return ResponseEntity.status(403).build();
    }
    // ... process action ...
}
```

**Read endpoints (§6B — entity ownership):**

```java
// CSP may only read its own csp_id. Customer reads own connection_id.
// Ops/Admin reads any entity. Gateway applies suppression per role.
@GetMapping("/payment/{csp_id}/wallet-summary")
public ResponseEntity<?> walletSummary(
        @PathVariable("csp_id") UUID cspId,
        @AuthenticationPrincipal JwtAuthenticationToken jwt) {
    
    var role = jwt.getToken().getClaims().get("role");
    var tokenEntityId = jwt.getToken().getClaims().get("csp_id");
    if ("CSP".equals(role) && !cspId.toString().equals(tokenEntityId)) {
        return ResponseEntity.status(403)
            .body(Map.of("error", "ENTITY_OWNERSHIP_VIOLATION"));
    }
    // ... return all fields — no suppression in service code ...
}
```

### Rule 7: Guards Must Be Exhaustive
*Locked in: Per-service build spec §5 handler tables*

Every handler must implement guards from the build spec §5 handler table. Guards must be mutually exhaustive — every possible state combination maps to exactly one of:
- **Proceed** — process normally
- **No-op** — 200 + specific log code (e.g., `LOG_SETTLED_CSP_SKIP`)
- **Error** — 4xx + specific log code (e.g., `LOG_CSP_NOT_FOUND`)

No undefined paths.

### Rule 8: Failure Behavior Must Match Spec Exactly
*Locked in: Per-service build spec §5 guard failure behavior tables*

Every guard failure must return the specific HTTP code and log code from the §5 handler table. No generic 500s for handled failure paths.

### Rule 9: Event Emission via ReplayAwareOutbox Only
*Locked in: CEF v2.0 §3.3 (replay suppression must happen before outbox write)*

**All event emission goes through `ReplayAwareOutbox.schedule()`. Never use `Outbox` directly. Never use `ApplicationEventPublisher`.**

```java
@Component
@RequiredArgsConstructor
public class ReplayAwareOutbox {
    
    private final Outbox outbox;

    public void schedule(DomainEvent event) {
        if (ReplayModeContext.isReplay()) {
            log.info("REPLAY_EMISSION_SUPPRESSED: event_type={}, event_id={}", 
                event.getEventType(), event.getEventId());
            return; // No outbox write. No dispatch.
        }
        outbox.schedule(event);
    }
}
```

**Why:** namastack-outbox persists events in `outbox_records` within the same transaction. After commit, it dispatches via `@OutboxEventHandler`. If `outbox.schedule()` is called during replay, the event WILL be persisted and dispatched — there is no way to suppress after the outbox write. Suppression must happen BEFORE the write.

**Enforcement:** Direct injection of `Outbox` (namastack's raw API) is prohibited in domain services. Only `ReplayAwareOutbox` may be injected. CI check: grep for `private.*Outbox outbox` (not `ReplayAwareOutbox`) = FAIL.

### Rule 10: All Data Needed at Dispatch Must Be Captured at Schedule Time
*Locked in: CEF v2.0 Two-Sided Event Model (producer side runs after commit, different thread)*

In namastack-outbox, the `@OutboxEventHandler` fires AFTER the transaction commits, potentially on a different thread. Any data needed in the dispatched event must be in the event payload at `outbox.schedule()` time.

**This means:**
- IDs from entities created in the same transaction must be flushed/saved before building the event
- MDC values (correlationId, causationId, actor) are captured by `OutboxContextProvider` — but business data is NOT
- Do not assume any local variable, request-scoped data, or ThreadLocal will be available at dispatch time

```java
// CORRECT — capture settlement PK before building event
@Transactional
public void handleSettlementLocked(SettlementLockedEvent event) {
    var record = new SettlementRecord(/* ... */);
    var saved = settlementRepository.save(record); // flush to get PK
    walletState.setActiveSettlementRecordId(saved.getId()); // store on entity
    
    replayAwareOutbox.schedule(new SettlementExecutionComplete(
        UUID.randomUUID().toString(),       // eventId
        saved.getId().toString(),           // settlementId — REAL PK
        MDC.get("correlationId"),           // captured by OutboxContextProvider
        // ...
    ));
}

// WRONG — assuming PK is available later
@Transactional
public void handleSettlementLocked(SettlementLockedEvent event) {
    var record = new SettlementRecord(/* ... */);
    settlementRepository.save(record);
    // ... later, in a different method or handler ...
    replayAwareOutbox.schedule(new SettlementExecutionComplete(
        UUID.randomUUID().toString(),
        UUID.randomUUID().toString(),  // WRONG — random placeholder
        // ...
    ));
}
```

### Rule 11: Scheduled Jobs via AWS EventBridge Scheduler Only

*Locked in: Infrastructure standardization, replay safety*

**Stack integration:** Services requiring scheduled execution must use AWS EventBridge Scheduler. No in-process scheduling libraries (Quartz, Spring @Scheduled, etc.).

**Pattern:**
```java
// Service handler for scheduled execution
@PostMapping("/scheduled/{job-type}")
@PreAuthorize("hasRole('SCHEDULER')")
public ResponseEntity<?> handleScheduledJob(
        @PathVariable String jobType,
        @RequestBody ScheduledJobPayload payload,
        @RequestHeader("X-Correlation-Id") String correlationId) {

    // Process scheduled job via standard handler pattern
    return coordinator.dispatch(new ScheduledJobTriggered(jobType, payload));
}
```

**Required configuration:**
- EventBridge Scheduler targets service `/scheduled/{job-type}` endpoint
- Permit.io role: `SCHEDULER` (AWS EventBridge identity)
- Correlation ID: EventBridge-generated UUID for tracking
- Idempotency: Standard `processed_events` table with schedule timestamp

**Build spec requirement:** Services using scheduling must declare scheduled job types in §2C Approved Inputs with:
- Job type (e.g., `WITHDRAWAL_TIMEOUT_SWEEP`, `SETTLEMENT_BATCH_TRIGGER`)
- Schedule expression (rate or cron)
- Timeout configuration
- Retry policy

**No local schedulers:** Services must NOT use `@Scheduled`, `TaskScheduler`, or any in-process timing mechanisms. All scheduling is external via EventBridge.

### Rule 12: Environment-Aware Configuration and Deployment

*Locked in: Multi-environment deployment, configuration isolation, infrastructure-as-code*

**Environment classification:** All services must support at minimum 4 environments with explicit configuration isolation:

| Environment | Purpose | Configuration Source | Security Level |
|-------------|---------|---------------------|----------------|
| **local** | Developer workstation | application-local.yml + .env | Minimal auth |
| **dev** | Integration testing | AWS Parameter Store + application-dev.yml | Basic auth |
| **staging** | Production mirror | AWS Parameter Store + application-staging.yml | Production-equivalent |
| **prod** | Production | AWS Parameter Store + application-prod.yml | Full security |

**Configuration hierarchy (Spring Boot order):**
```yaml
# Precedence order (highest to lowest):
1. Environment variables (AWS_*, SPRING_*, SERVICE_*)
2. AWS Parameter Store (/wiom/{environment}/{service}/)
3. application-{profile}.yml (environment-specific)
4. application.yml (defaults)
```

**Environment-specific patterns:**

#### Database Configuration
```yaml
# application-prod.yml
spring:
  datasource:
    url: ${DB_URL} # From Parameter Store: /wiom/prod/{service}/db-url
    username: ${DB_USERNAME} # From Parameter Store: /wiom/prod/{service}/db-username
    password: ${DB_PASSWORD} # From Parameter Store: /wiom/prod/{service}/db-password (encrypted)
  jpa:
    hibernate:
      ddl-auto: validate # NEVER 'update' in production
    show-sql: false

# application-dev.yml
spring:
  jpa:
    hibernate:
      ddl-auto: update # Allowed in dev only
    show-sql: true
```

#### AWS Service Configuration
```yaml
# application-prod.yml
aws:
  eventbridge:
    scheduler:
      role-arn: ${EVENTBRIDGE_SCHEDULER_ROLE_ARN}
      group-name: wiom-prod-schedulers
  glue:
    registry:
      name: wiom-prod-schemas

# application-dev.yml
aws:
  eventbridge:
    scheduler:
      role-arn: ${EVENTBRIDGE_SCHEDULER_ROLE_ARN}
      group-name: wiom-dev-schedulers
  glue:
    registry:
      name: wiom-dev-schemas
```

#### Permit.io Configuration
```yaml
# Environment-specific PDP endpoints
permit:
  pdp:
    url: ${PERMIT_PDP_URL} # Different per environment
    token: ${PERMIT_API_KEY} # From Parameter Store, encrypted
```

#### External Service Integration
```java
@ConfigurationProperties(prefix = "external.services")
public class ExternalServiceConfig {
    private Map<String, ServiceEndpoint> endpoints;

    public record ServiceEndpoint(
        String baseUrl,
        String apiKey,
        Duration timeout,
        int maxRetries
    ) {}
}
```

**Feature flags per environment:**
```yaml
features:
  enforcement-v2: ${FEATURE_ENFORCEMENT_V2:false} # Parameter Store per env
  customer-dashboard: ${FEATURE_CUSTOMER_DASHBOARD:false}
  audit-enhanced: ${FEATURE_AUDIT_ENHANCED:true} # Different defaults per env
```

**Logging configuration:**
```yaml
# application-prod.yml
logging:
  level:
    com.wiom: INFO
    org.springframework.security: WARN
  pattern:
    console: "[%d{ISO8601}] [%thread] %-5level [%logger{36}] [%X{correlationId:-}] - %msg%n"

# application-dev.yml
logging:
  level:
    com.wiom: DEBUG
    org.springframework.security: DEBUG
```

**Security configurations:**
```yaml
# application-prod.yml
security:
  require-ssl: true
  session-timeout: PT15M
  max-sessions: 1

# application-dev.yml
security:
  require-ssl: false
  session-timeout: PT60M
  max-sessions: 5
```

**Required environment variables (all services):**
```bash
# Runtime identification
ENVIRONMENT=${ENVIRONMENT}           # dev/staging/prod
SERVICE_NAME=${SERVICE_NAME}         # payment-svc, compensation-svc, etc.
SERVICE_VERSION=${SERVICE_VERSION}   # From CI/CD pipeline

# AWS configuration
AWS_REGION=${AWS_REGION}
AWS_ACCOUNT_ID=${AWS_ACCOUNT_ID}

# Database (from Parameter Store)
DB_URL=${DB_URL}
DB_USERNAME=${DB_USERNAME}
DB_PASSWORD=${DB_PASSWORD}

# External integrations
PERMIT_PDP_URL=${PERMIT_PDP_URL}
PERMIT_API_KEY=${PERMIT_API_KEY}
REDIS_URL=${REDIS_URL}

# Feature flags (from Parameter Store)
FEATURE_*=${FEATURE_*}
```

**Deployment validation:**
```java
@Component
public class EnvironmentValidator {

    @EventListener
    public void validateEnvironment(ContextRefreshedEvent event) {
        // Validate all required environment variables are present
        // Validate database connectivity
        // Validate external service connectivity (staging/prod only)
        // Validate Permit.io PDP accessibility
        // Fail fast if any validation fails
    }
}
```

**Environment isolation rules:**
- **Local**: May use H2, embedded Redis, mock external services
- **Dev**: Must use real PostgreSQL, real Redis, may mock external services
- **Staging**: Must mirror production exactly (same AWS services, same configuration patterns)
- **Prod**: Full security, encrypted secrets, monitoring, alerting

**What NOT to do per environment:**

| Environment | Prohibited |
|-------------|-----------|
| **Prod** | DDL auto-update, debug logging, relaxed security, hardcoded secrets |
| **Staging** | Different infrastructure than prod, mock services |
| **Dev** | Production secrets, production database access |
| **Local** | Real external service calls without mocking |

**Infrastructure-as-Code requirement:** All environment-specific infrastructure (Parameter Store paths, IAM roles, security groups) must be defined in Terraform/CDK with environment-specific variable files.

---

# ═══════════════════════════════════════════════
# ZONE B — IMPLEMENTATION PATTERNS
# These are illustrative implementations of upstream-locked contracts.
# If a pattern here conflicts with CEF v2.0 or the build spec, the
# upstream document wins. These examples exist so the agent can produce
# working code — not to define architecture.
# ═══════════════════════════════════════════════

## EVENT PROCESSING ARCHITECTURE

### Two-Sided Model (CEF v2.0)

```
PRODUCER SIDE (emitting service):
  domain handler
    → replayAwareOutbox.schedule(event)       [same transaction as state mutation]
    → [transaction commits]
    → namastack-outbox polls outbox_records
    → @OutboxEventHandler triggers HttpRoutingPublisher
    → Glue Schema validation (pre-dispatch)
    → Permit.io authorization check (outbound)
    → HTTP dispatch to consumer(s) per Redis routing registry

CONSUMER SIDE (receiving service):
  HTTP arrives at EventController
    → ServiceAuthorizationFilter (Permit.io PDP — inbound auth)
    → CorrelationFilter (X-Correlation-Id → MDC, X-Causation-Event-Id → MDC)
    → OrderedDispatchCoordinator
    → EventOrderingBuffer (CEF §1)
    → PrecedenceResolver (CEF §2)
    → IdempotencyCheck (processed_events — CEF §4)
    → domain handler
    → [if handler emits, this service becomes producer — producer side runs]
```

### Controller Pattern — Three Controllers Per Service

```java
// 1. EventController — routed events (service-to-service via HttpRoutingPublisher)
@RestController
@RequestMapping("/{domain}")
@RequiredArgsConstructor
public class EventController {
    
    private final OrderedDispatchCoordinator coordinator;

    @PostMapping("/settlement-locked")
    public ResponseEntity<?> handleSettlementLocked(
            @RequestHeader("X-Source-Service") String sourceService,
            @RequestHeader("X-Correlation-Id") String correlationId,
            @RequestHeader("X-Causation-Event-Id") String causationEventId,
            @RequestHeader("X-Schema-Version") String schemaVersion,
            @RequestBody SettlementLockedEvent event) {
        // Permit.io ServiceAuthorizationFilter already verified caller
        // CorrelationFilter already populated MDC
        return coordinator.dispatch(event, sourceService);
    }
}

// 2. IngressController — app actions (CSP App / Customer App)
@RestController
@RequestMapping("/{domain}/ingress")
@RequiredArgsConstructor
public class IngressController {
    
    private final OrderedDispatchCoordinator coordinator;

    @PostMapping("/withdraw")
    public ResponseEntity<?> withdraw(
            @PathVariable("csp_id") UUID cspId,
            @RequestHeader("X-Idempotency-Token") String token,
            @AuthenticationPrincipal JwtAuthenticationToken jwt,
            @RequestBody WithdrawRequest request) {
        // JWT auth check (CSP identity)
        // Rate limit check
        // Input validation (strict — untrusted input)
        // Convert to domain command → pass to ordering coordinator
    }
}

// 3. ReadController — §6B read endpoints
@RestController
@RequestMapping("/{domain}")
@RequiredArgsConstructor
public class ReadController {

    @GetMapping("/{csp_id}/wallet-summary")
    public ResponseEntity<?> walletSummary(
            @PathVariable("csp_id") UUID cspId,
            @AuthenticationPrincipal JwtAuthenticationToken jwt) {
        // No state mutation, no event emission, no side effects
        // Return ReadResponse<WalletSummary> with standard envelope
    }
}
```

### Correlation Filter (Mandatory — Wire First)

```java
@Component
public class CorrelationFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                     HttpServletResponse response,
                                     FilterChain chain) throws ServletException, IOException {
        try {
            // Routed events
            String correlationId = request.getHeader("X-Correlation-Id");
            String causationEventId = request.getHeader("X-Causation-Event-Id");
            String sourceService = request.getHeader("X-Source-Service");

            if (correlationId != null) MDC.put("correlationId", correlationId);
            if (causationEventId != null) MDC.put("causationEventId", causationEventId);
            if (sourceService != null) MDC.put("actor", sourceService);

            // Ingress — generate correlationId if not present
            if (correlationId == null) {
                MDC.put("correlationId", UUID.randomUUID().toString());
            }

            chain.doFilter(request, response);
        } finally {
            MDC.clear();
        }
    }
}
```

### OutboxContextProvider (Mandatory — Bridges Async Boundary)

```java
@Component
public class WiomOutboxContextProvider implements OutboxContextProvider {

    @Override
    public Map<String, String> captureContext() {
        return Map.of(
            "correlationId", Objects.requireNonNullElse(MDC.get("correlationId"), ""),
            "causationEventId", Objects.requireNonNullElse(MDC.get("causationEventId"), ""),
            "actor", Objects.requireNonNullElse(MDC.get("actor"), "system")
        );
    }

    @Override
    public void restoreContext(Map<String, String> context) {
        context.forEach(MDC::put);
    }
}
```

**Why this exists:** namastack-outbox's `@OutboxEventHandler` fires on a polling thread after transaction commit. MDC (ThreadLocal) is empty on that thread. Without this provider, the HttpRoutingPublisher would send events with null correlationId, null causationId, and null actor in all HTTP headers.

### Event Ordering Buffer (CEF §1 — Consumer Side)

Only implement if CEF §11 matrix says YES for this service.

```java
@Component
@RequiredArgsConstructor
public class EventOrderingBuffer {
    
    private final ProcessedEventsRepository processedEventsRepository;

    public BufferResult buffer(DomainEvent event) {
        Instant lastProcessed = getLastProcessedTimestamp(event.getPartitionKey());

        // Late event rejection — strictly less than (not equal)
        // Events with timestamp == last_processed must pass to precedence resolver
        if (event.getEventTimestamp().isBefore(lastProcessed)) {
            processedEventsRepository.save(new ProcessedEvent(
                event.getEventId(), event.getPartitionKey(),
                "FAILED", Instant.now(), null,
                Map.of("reason", "LATE_EVENT_REJECTED")
            ));
            log.warn("LOG_LATE_EVENT_REJECTED event_id={} partition_key={} event_ts={} last_ts={}",
                event.getEventId(), event.getPartitionKey(),
                event.getEventTimestamp(), lastProcessed);
            // CRITICAL: return HTTP 200 for routed events.
            // namastack-outbox interprets non-200 as failure and retries.
            // A late event is intentionally rejected, not a delivery failure.
            return BufferResult.REJECTED_RETURN_200;
        }
        // ... buffer and flush logic ...
    }
}
```

### Replay Isolation (CEF §3)

```java
public class ReplayModeContext {
    private static final ThreadLocal<Boolean> REPLAY_MODE = ThreadLocal.withInitial(() -> false);

    public static boolean isReplay() { return REPLAY_MODE.get(); }
    public static void setReplay(boolean enabled) { REPLAY_MODE.set(enabled); }
    public static void clear() { REPLAY_MODE.remove(); }
}

// Command events during replay:
if (ReplayModeContext.isReplay() && "COMMAND".equals(event.getEventClass())) {
    processedEventsRepository.save(new ProcessedEvent(
        event.getEventId(), event.getPartitionKey(),
        "REPLAY_SKIPPED", Instant.now(), null, null
    ));
    log.info("LOG_REPLAY_COMMAND_SKIPPED event_id={}", event.getEventId());
    return ResponseEntity.ok().build();
}

// Special case: SYSTEM_DEACTIVATION during replay
if (ReplayModeContext.isReplay() && "SYSTEM_DEACTIVATION".equals(event.getEventType())) {
    log.error("REPLAY_REQUIRES_MANUAL_REVIEW event_id={} entity_id={}",
        event.getEventId(), event.getEntityId());
    return ResponseEntity.ok().build();
}
```

---

## ENVIRONMENT CONFIGURATION PATTERNS

### Configuration Properties Loading

```java
// External service configuration with environment-specific values
@ConfigurationProperties(prefix = "external.services")
@Validated
public class ExternalServiceConfig {
    @NotEmpty
    private Map<String, ServiceEndpoint> endpoints = new HashMap<>();

    public record ServiceEndpoint(
        @NotBlank String baseUrl,
        String apiKey,
        @NotNull Duration timeout,
        @Min(1) int maxRetries,
        boolean enabled
    ) {}

    // Getters for endpoints map
}

// Usage in service
@Service
@RequiredArgsConstructor
public class DownstreamServiceClient {
    private final ExternalServiceConfig config;
    private final RestTemplate restTemplate;

    public void callPartnerService(String payload) {
        var endpoint = config.getEndpoints().get("partner-service");
        if (!endpoint.enabled()) {
            throw new ServiceUnavailableException("Partner service disabled in this environment");
        }
        // Use endpoint.baseUrl(), endpoint.timeout(), etc.
    }
}
```

### Environment-Aware Bean Configuration

```java
@Configuration
public class EnvironmentSpecificConfig {

    @Bean
    @Profile("local")
    public DataSource localDataSource() {
        return new EmbeddedDatabaseBuilder()
            .setType(EmbeddedDatabaseType.H2)
            .build();
    }

    @Bean
    @Profile({"dev", "staging", "prod"})
    public DataSource cloudDataSource() {
        var dataSource = new HikariDataSource();
        dataSource.setJdbcUrl(getRequiredEnvVar("DB_URL"));
        dataSource.setUsername(getRequiredEnvVar("DB_USERNAME"));
        dataSource.setPassword(getRequiredEnvVar("DB_PASSWORD"));
        return dataSource;
    }

    @Bean
    @Profile("prod")
    public RedisConnectionFactory prodRedisConnectionFactory() {
        return LettuceConnectionFactory.createStandalone(getRequiredEnvVar("REDIS_URL"));
    }

    @Bean
    @Profile({"local", "dev"})
    public RedisConnectionFactory devRedisConnectionFactory() {
        return new LettuceConnectionFactory(); // localhost defaults
    }

    private String getRequiredEnvVar(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Required environment variable not set: " + name);
        }
        return value;
    }
}
```

### Feature Flag Implementation

```java
@ConfigurationProperties(prefix = "features")
public class FeatureFlags {
    private boolean enforcementV2 = false;
    private boolean customerDashboard = false;
    private boolean auditEnhanced = false;

    // getters/setters
}

// Usage in handlers
@Service
@RequiredArgsConstructor
public class CompensationHandler {
    private final FeatureFlags featureFlags;

    public void handlePostureChanged(PostureChangedEvent event) {
        if (featureFlags.isEnforcementV2()) {
            // New enforcement logic
            handlePostureChangedV2(event);
        } else {
            // Legacy logic
            handlePostureChangedV1(event);
        }
    }
}
```

### Parameter Store Integration

```java
@Component
@ConfigurationProperties(prefix = "aws.parameter-store")
public class ParameterStoreConfig {
    private String prefix; // /wiom/{environment}/{service}/
    private Duration cacheTtl = Duration.ofMinutes(5);

    // getters/setters
}

@Service
@RequiredArgsConstructor
public class ParameterStoreService {
    private final SsmClient ssmClient;
    private final ParameterStoreConfig config;
    private final Map<String, CachedParameter> cache = new ConcurrentHashMap<>();

    public String getParameter(String name) {
        var fullPath = config.getPrefix() + name;
        var cached = cache.get(fullPath);

        if (cached != null && cached.isValid(config.getCacheTtl())) {
            return cached.value();
        }

        try {
            var response = ssmClient.getParameter(GetParameterRequest.builder()
                .name(fullPath)
                .withDecryption(true)
                .build());

            var value = response.parameter().value();
            cache.put(fullPath, new CachedParameter(value, Instant.now()));
            return value;
        } catch (ParameterNotFoundException e) {
            throw new ConfigurationException("Required parameter not found: " + fullPath);
        }
    }

    private record CachedParameter(String value, Instant fetchedAt) {
        boolean isValid(Duration ttl) {
            return Instant.now().isBefore(fetchedAt.plus(ttl));
        }
    }
}
```

### Environment Validation on Startup

```java
@Component
@RequiredArgsConstructor
public class EnvironmentValidator {
    private final DataSource dataSource;
    private final RedisConnectionFactory redisFactory;
    private final ExternalServiceConfig externalConfig;

    @EventListener
    public void validateEnvironment(ApplicationReadyEvent event) {
        validateDatabase();
        validateRedis();
        validateExternalServices();
        validateRequiredEnvironmentVariables();
    }

    private void validateDatabase() {
        try (var connection = dataSource.getConnection()) {
            var valid = connection.isValid(5); // 5 second timeout
            if (!valid) {
                throw new IllegalStateException("Database connection validation failed");
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Database not accessible", e);
        }
    }

    private void validateRequiredEnvironmentVariables() {
        var required = List.of("ENVIRONMENT", "SERVICE_NAME", "AWS_REGION",
                               "DB_URL", "PERMIT_PDP_URL");
        var missing = required.stream()
            .filter(var -> System.getenv(var) == null)
            .toList();

        if (!missing.isEmpty()) {
            throw new IllegalStateException("Missing required environment variables: " + missing);
        }
    }

    private void validateExternalServices() {
        // Only validate in staging/prod - dev/local may use mocks
        var environment = System.getenv("ENVIRONMENT");
        if ("staging".equals(environment) || "prod".equals(environment)) {
            // Test connectivity to critical external services
            testPermitPdpConnectivity();
            testEventBridgeAccess();
        }
    }
}
```

---

## DATABASE CONVENTIONS

### Table Naming

```sql
-- snake_case for everything. Dedicated RDS per service.
CREATE TABLE wallet_states (...);
CREATE TABLE settlement_records (...);
CREATE TABLE processed_events (...);  -- consumer-side dedup (CEF-managed)
-- outbox_records managed by namastack-outbox Flyway migration (do not create manually)
CREATE TABLE withdrawal_requests (...);
CREATE TABLE withdrawal_executions (...);
CREATE TABLE deposit_ledger (...);
CREATE TABLE csp_bank_accounts (...);
```

### namastack-outbox Migration

Include namastack-outbox's Flyway migration in your service's migration set. Do NOT create `outbox_records` manually — namastack manages its own schema.

```yaml
# application.yml
# Values below are operational defaults. They are tunable without OS amendment.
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
```

### Audit Log (Every Service — Same Transaction)

```sql
CREATE TABLE {service}_audit_log (
    audit_id           BIGSERIAL PRIMARY KEY,
    table_name         VARCHAR(100) NOT NULL,
    operation          VARCHAR(10) NOT NULL,
    old_row            JSONB,
    new_row            JSONB,
    changed_at         TIMESTAMP NOT NULL DEFAULT NOW(),
    trigger_event_id   UUID,
    trigger_event_type VARCHAR(100)
);
```

Audit log write is part of the same `@Transactional` as the state mutation. Never async.

Services needing relationship-context in audit: CLS (add csp_id), PS (add csp_id), CS (add csp_id), SRS (add csp_id), DAS (add zone_id).

### Optimistic Locking

```java
@Entity
@Table(name = "wallet_states")
public class WalletState {
    @Id
    @Column(name = "csp_id")
    private UUID cspId;

    @Column(name = "wallet_balance")
    private long walletBalance;

    @Version
    @Column(name = "version")
    private int version;
}
```

Retry on `OptimisticLockException` — max 3 retries with full recompute.

### Enum Storage Patterns

**Authority:** Enum values are defined upstream (ESR/SPR/OS). Build specs reference these enums in business logic. This section defines how to implement storage for those enums.

**Rule:** No service may add, remove, or modify enum values. If a build spec references an undefined enum, STOP and flag as GAP-CONTRACT.

#### Storage Decision Matrix

| Criteria | Pattern | Implementation |
|----------|---------|---------------|
| Simple enum (≤3 values, no metadata, unlikely to change) | Database enum type or check constraint | `CREATE TYPE status_enum AS ENUM ('ACTIVE', 'INACTIVE', 'PENDING');` |
| Complex enum (>3 values OR has metadata OR may evolve) | Lookup table | See pattern below |
| Cross-service enum (appears in events/ESR) | Always lookup table | Ensures consistency across services |

#### Lookup Table Pattern (Standard)

```sql
CREATE TABLE {enum_name}_types (
    code VARCHAR(50) PRIMARY KEY,           -- matches ESR/SPR value exactly
    display_name VARCHAR(100) NOT NULL,     -- human-readable label
    description TEXT,                       -- detailed explanation
    active BOOLEAN NOT NULL DEFAULT true,   -- soft delete for deprecated values
    sort_order INTEGER,                     -- UI display order
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);

-- Reference pattern in business entity tables
CREATE TABLE some_business_entity (
    id UUID PRIMARY KEY,
    status_code VARCHAR(50) NOT NULL,
    -- other fields...
    FOREIGN KEY (status_code) REFERENCES status_types(code)
);
```

#### Implementation Rules

1. **Enum table naming:** `{singular_enum_name}_types` (e.g., `settlement_status_types`, `detection_source_types`)
2. **Code field:** Must exactly match values from ESR/SPR/OS. No local variations.
3. **Active flag:** Use soft delete pattern. Never hard delete enum values that exist in historical data.
4. **Data seeding:** Include Flyway migration to populate enum values from upstream definition.
5. **Java mapping:** Create corresponding enum class that mirrors the lookup table.

#### Java Enum Implementation

```java
// Mirrors the lookup table structure
public enum SettlementStatus {
    PENDING("PENDING", "Pending Settlement"),
    IN_PROGRESS("IN_PROGRESS", "Settlement In Progress"),
    COMPLETED("COMPLETED", "Settlement Completed"),
    FAILED("FAILED", "Settlement Failed");

    private final String code;
    private final String displayName;

    SettlementStatus(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }

    // getters...
}

// JPA entity reference
@Entity
public class Settlement {
    @Enumerated(EnumType.STRING)
    @Column(name = "status_code")
    private SettlementStatus status;
    // ...
}
```

#### Data Seeding Migration Example

```sql
-- V003__seed_settlement_status_types.sql
INSERT INTO settlement_status_types (code, display_name, description, sort_order) VALUES
('PENDING', 'Pending Settlement', 'Settlement request received and queued', 1),
('IN_PROGRESS', 'Settlement In Progress', 'Settlement currently being processed', 2),
('COMPLETED', 'Settlement Completed', 'Settlement successfully completed', 3),
('FAILED', 'Settlement Failed', 'Settlement processing failed', 4);
```

#### Tests Required

```java
@Test
void enumValuesMatchUpstreamDefinition() {
    // Assert Java enum values exactly match ESR/SPR definition
    // Assert lookup table values exactly match ESR/SPR definition
    // Fail if any local variation detected
}

@Test
void noOrphanedEnumValues() {
    // Assert all enum codes used in business entities exist in lookup table
    // Assert all active enum types are actually used somewhere
}
```

#### What NOT to Do

| Prohibited | Why |
|------------|-----|
| Add enum values not in ESR/SPR | Values must be upstream-governed |
| Use generic "status" table for multiple enums | Each enum gets its own table |
| Hard delete enum values | Breaks historical data integrity |
| Use integer codes instead of string codes | String codes are self-documenting and match ESR |
| Skip foreign key constraints | Referential integrity is mandatory |

---

## TRANSACTION RULES

Every state mutation follows this pattern:

```java
@Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
public ResponseEntity<?> handleEvent(SomeEvent event) {
    // 1. Idempotency check (processed_events — consumer side)
    // 2. Auth check (already done by ServiceAuthorizationFilter for routed events)
    // 3. Semantic validation
    // 4. Guard checks (all must pass — exhaustive per spec)
    // 5. State mutation
    // 6. Audit log write (same transaction)
    // 7. processed_events write (same transaction)
    // 8. replayAwareOutbox.schedule(event) — persists to outbox_records (same transaction)
    //    namastack-outbox dispatches AFTER commit, on polling thread
    // ALL of steps 1-8 commit or roll back together
}
```

**Key difference from v1.0:** Step 8 used to be `HttpRoutingPublisher.publish()` which dispatched synchronously within the transaction. Now it is `replayAwareOutbox.schedule()` which writes to `outbox_records` in the same transaction but dispatches asynchronously after commit. The atomicity guarantee is preserved — state + outbox row commit together. Dispatch is eventual but guaranteed (namastack retries on failure).

---

## CORRELATION vs TRACE — Never Mix

```java
// CorrelationFilter populates MDC on every inbound request:
//   X-Correlation-Id     → MDC "correlationId"
//   X-Causation-Event-Id → MDC "causationEventId"  
//   X-Source-Service      → MDC "actor"
//   traceId is set automatically by Micrometer/OpenTelemetry — never overwrite

// In event builders:
new SomeEvent(
    UUID.randomUUID().toString(),          // eventId
    MDC.get("correlationId"),              // from CorrelationFilter → OutboxContextProvider
    MDC.get("causationEventId"),           // from CorrelationFilter → OutboxContextProvider
    MDC.get("actor"),                      // from CorrelationFilter → OutboxContextProvider
    Instant.now()
);

// WRONG — using traceId for correlationId
MDC.get("traceId")  // This is OpenTelemetry's trace — NOT domain correlation
```

---

## INGRESS ENDPOINT RULES

```java
@RestController
@RequestMapping("/{domain}/ingress")
public class IngressController {
    // 1. Endpoint convention: POST /{domain}/ingress/{action-kebab-case}
    // 2. Auth: API Gateway JWT — not ServiceAuthorizationFilter (Permit.io is for service-to-service)
    // 3. Idempotency: X-Idempotency-Token required — 400 if missing, UUID v4 format
    // 4. Validation: STRICT — untrusted input
    // 5. Rate limiting: per-CSP, configurable — 429 + Retry-After if exceeded
    // 6. Ordering: ingress events enter the SAME ordering buffer as routed events
    // 7. CANONICAL EMISSION RULE: every successful ingress MUST emit a canonical
    //    event via replayAwareOutbox.schedule(). If state changed but no outbox row = BUG.
}
```

---

## READ ENDPOINT RULES (§6B)

```java
@RestController
@RequestMapping("/{domain}")
public class ReadController {
    // 1. GET only — no state mutation, no event emission, no side effects
    // 2. Return all fields service owns — no suppression in service code
    // 3. No cross-service DB reads — only this service's own tables
    // 4. Standard response envelope on every response
    // 5. Freshness: last_updated_at = max(last event timestamp for this entity)
    // 6. Pagination where spec says so — page, size, has_more
    // 7. May compute derived fields per §6B (e.g., available_balance)
    //    but must not introduce decisions not in the spec
    // 8. Entity ownership: CSP reads own csp_id only, customer reads own connection_id only,
    //    ops/admin reads any entity. Enforce in every read handler.
}
```

---

## TESTABILITY SURFACES — Generate Alongside Handlers

**CRITICAL: Admin/test endpoints must never be enabled in production.** All gated by `@Profile("test", "qa")` + `@PreAuthorize("hasRole('ADMIN')")`. Must also be excluded from production gateway routes and mesh paths. Two layers: code-level profile gate + infrastructure-level network exclusion.

### 1. Internal State Lookup

```java
@Profile({"test", "qa"})
@GetMapping("/admin/{entity_id}/state")
@PreAuthorize("hasRole('ADMIN')")
public ResponseEntity<?> getInternalState(@PathVariable UUID entityId) {
    // Return full internal state: state machine position, processed_events,
    // pending outbox_records, active timers
}
```

### 2. Async Job Trigger

```java
@Profile({"test", "qa"})
@PostMapping("/admin/trigger-batch/{job-name}")
@PreAuthorize("hasRole('ADMIN')")
public ResponseEntity<?> triggerBatch(@PathVariable String jobName) {
    // Trigger named batch job immediately, return result
}
```

### 3. Clock Override

```java
@Component
@Profile({"test", "qa"})
public class OverridableClock {
    private Instant override = null;
    public Instant now() { return override != null ? override : Instant.now(); }
    public void setOverride(Instant time) { this.override = time; }
    public void clearOverride() { this.override = null; }
}
// All business logic uses clock.now() instead of Instant.now()
```

---

## TEST GENERATION RULES

### For Every Consumed Event Handler

```
1. Happy path — event processed, state mutated correctly
2. Idempotency — same event_id + partition_key twice → second is no-op, LOG_DUPLICATE
3. Auth — Permit.io denies caller → 403 (ServiceAuthorizationFilter blocks)
4. Guard: entity not found → 404 + specific log code
5. Guard: terminal state → 200 no-op + specific log code
6. Guard: duplicate business condition → 200 no-op + specific log code
7. Invalid payload — missing required field → 400
8. All §5 guard failure paths from handler table — one test per path
9. Late event → 200 returned (not 4xx), processed_events = FAILED
10. Verify outbox_records row created for emitted event (if handler emits)
```

### For Every Ingress Endpoint

```
1. Happy path — action succeeds, canonical event in outbox_records
2. Idempotency — same X-Idempotency-Token → same response, no second outbox row
3. Missing idempotency token → 400
4. Auth — wrong CSP's JWT → 403
5. Auth — expired JWT → 401
6. Auth — no JWT → 401
7. Validation — each required field missing → 400 with field-specific error
8. Validation — each field with invalid type/format → 400
9. Rate limit exceeded → 429
10. Canonical emission — assert outbox_records row on success, no row on failure
```

### For Every §6B Read Endpoint

```
1. Happy path — returns all §6B fields with correct types
2. Entity not found → 404
3. Response envelope — data_freshness, last_updated_at, service, version all present
4. No extra fields beyond §6B
5. No missing fields from §6B
6. Auth — unauthorized caller → 403 or 401
7. Auth — CSP token accessing different CSP's data → 403 ENTITY_OWNERSHIP_VIOLATION
8. Pagination (if applicable) — page boundaries, has_more, no duplicates
9. Empty state — entity exists but no data yet → 200 with empty/zero values, not 404
```

### Contract Conformance Tests (Run on Every Build)

```java
@Test
void allDtosUseSnakeCase() {
    // Serialize every event record and DTO via ObjectMapper
    // Assert all JSON keys match snake_case pattern
    // Fail if any camelCase key found
}

@Test  
void noDirectOutboxInjection() {
    // Scan all @Component/@Service classes
    // Assert no field of type Outbox (only ReplayAwareOutbox allowed)
    // Fail if direct Outbox injection found
}

@Test
void allEmittedEventsHaveFullEnvelope() {
    // For every class implementing DomainEvent
    // Assert all envelope fields are non-null in test fixtures
}
```

---

## WHAT NOT TO DO

| Rule | Explanation |
|---|---|
| Do not add fields not in the spec | If §6B doesn't list it, don't return it |
| Do not omit fields that are in the spec | If §6B lists it, you must return it |
| Do not use camelCase in wire format | Every payload must serialize as snake_case |
| Do not skip idempotency | Every handler and every ingress endpoint needs dedup |
| Do not skip auth | Permit.io for routed events, JWT for ingress |
| Do not leave undefined guard paths | Every state combination must have a defined outcome |
| Do not emit events without full envelope | DomainEvent interface fields are mandatory |
| Do not call outbox.schedule() directly | Use ReplayAwareOutbox only |
| Do not write audit logs asynchronously | Same transaction as state mutation |
| Do not read other services' databases | Each service reads only its own dedicated RDS |
| Do not apply role-based suppression in service code | Gateway suppresses — service returns all fields |
| Do not overwrite traceId with correlationId | Two separate MDC keys, two separate concepts |
| Do not invent behavior to fill spec gaps | STOP and flag — a gap is better than a wrong guess |
| Do not hardcode time-dependent values | Use injectable OverridableClock |
| Do not assume data is available after transaction commit | Capture everything at outbox.schedule() time (Rule 10) |
| Do not read or write outbox_records directly | namastack-outbox owns that table |
| Do not return 4xx for late routed events | Return 200 — namastack interprets non-200 as failure and retries infinitely |
| Do not repair incomplete specs by copying from other services | If Service A's spec has a gap, the answer is STOP — not "copy from Service B." Each spec is an independent contract. |

---

## PER-SERVICE CONTEXT LOADING

When building a specific service, load these documents into context:

1. **Build spec for this service** (§0-§12) — what to build
2. **§6B for this service** — read endpoints
3. **This CLAUDE.md** — how to build (you're reading it now)
4. **CEF v2.0** — cross-service execution patterns
5. **ESR payloads for this service's consumed + emitted events** — exact wire format

Do not use other services' specs to fill gaps in the current service's spec. Referencing another service's spec for understanding a shared contract is fine — copying patterns or behaviors from it to fill a gap is not. If a contradiction appears between build spec, ESR, CEF, or this file — stop and flag the conflict. Do not resolve contradictions by choosing one document over another.

---

## PR BUILD SUMMARY (Mandatory Per Service)

Every PR must include a `build-summary/{SERVICE}_BUILD_SUMMARY.md` with:

1. Spec version cited (e.g., PS_Build_Spec_v1_5)
2. CEF version (CEF v2.0)
3. All handlers listed by name, mapped to §5 spec section
4. All emitted events listed with ESR IDs
5. All commands listed
6. What is NOT implemented (with rationale)

PR cannot be merged without this file.

---

## CHANGE LOG (v1.0 → v2.0)

| Area | v1.0 | v2.0 | Why |
|---|---|---|---|
| Language | Kotlin | Java 21 (records, sealed interfaces) | D-04 decision |
| Event dispatch | ApplicationEventPublisher (sync, same thread) | ReplayAwareOutbox → namastack-outbox (async, different thread after commit) | namastack-outbox architecture |
| Replay suppression | At HttpRoutingPublisher (suppress dispatch) | At ReplayAwareOutbox (suppress before outbox write) | Can't suppress after namastack writes to outbox_records |
| Auth (routed events) | X-Source-Service header trust | Permit.io PDP via ServiceAuthorizationFilter (mTLS identity) | Cryptographic vs spoofable |
| Context propagation | ThreadLocal (same thread) | OutboxContextProvider (captures at schedule, restores at handler) | Outbox handler runs on different thread |
| Data availability | All local variables in scope at dispatch time | Must capture everything at outbox.schedule() time (Rule 10) | Thread boundary between schedule and dispatch |
| Outbox table | Not explicit | outbox_records (namastack-managed, do not touch directly) | Producer-side dispatch tracking |
| Schema validation | Build-time only | Build-time (Java records) + runtime (Glue Schema Registry) | Pre-dispatch validation catches version drift |
| JacksonConfig | No global strategy | Global SNAKE_CASE + per-field @JsonProperty | Safety net for future DTOs |
| PR summary | Not required | Mandatory build-summary/ folder | Adit review finding |
| Scheduled jobs | In-process (@Scheduled, TaskScheduler) | AWS EventBridge Scheduler (external HTTP calls) | Infrastructure standardization, replay safety |
| Environment support | Minimal (@Profile test/qa only) | Full multi-environment (local/dev/staging/prod) + configuration hierarchy | Configuration isolation, deployment consistency |
| New rules | — | Rule 9 (ReplayAwareOutbox), Rule 10 (capture at schedule time), Rule 11 (EventBridge Scheduler), Rule 12 (Environment Configuration) | namastack + deployment discipline |

---

*CLAUDE.md v2.0 — Wiom Backend Code Generation Rules | March 27, 2026*
*Stack: Java 21 + Spring Boot 3.x + namastack-outbox + PostgreSQL (dedicated RDS) + AWS EventBridge Scheduler*
*Authority: Build Spec + CEF v2.0 → This file → Code*
