# Enforcement Service (ES)

**Generated from ES Build Spec v1.1 APPROVED**

## Overview

The Enforcement Service is responsible for determining and maintaining the enforcement posture for each CSP in the Wiom platform. ES operates two parallel, independent state machines:

- **Performance Track**: CLEAR → PATTERN_WATCH → RESTRICTED → PRE_EXIT
- **Integrity Track**: FPV_CLEAR → FPV_FLAGGED → FPV_SUSPENDED → FPV_TERMINATED

ES resolves these tracks into a single authoritative outward posture using precedence rules where integrity consequences supersede performance consequences.

## Architecture

- **Stack**: Java 21 + Spring Boot 3.x + Spring Modulith
- **Database**: PostgreSQL with dedicated RDS instance
- **Event System**: namastack-outbox pattern via Spring Modulith
- **Authorization**: Permit.io integration (ServiceAuthorizationFilter)
- **Schema Registry**: AWS Glue integration
- **Routing**: HttpRoutingPublisher with Redis registry

## Core Components

### Domain Model

- `EnforcementPosture` - Main entity representing CSP enforcement state
- State enums: `PerformanceState`, `IntegrityState`, `ResolvedPosture`
- Support enums: `DominantTrack`, `FpvType`, `FpvSeverity`, `FpvAppealStatus`

### Domain Events

**Canonical Events (External)**:
- `EnforcementPostureUpdated` - Consumed by CS and DAS
- `CapabilityResetTriggered` - Consumed by CIS for intervention lifecycle
- `ResetCleared` - Emitted on CI recovery completion
- `EsHealthyCycleConfirmed` - Per-cycle health proof consumed by CS

**Internal Events** (ENFORCE_TRIGGER_*):
- Self-consumed for audit trail and state machine separation
- Never dispatched externally per build spec

### HTTP Endpoints

**Event Consumption** (POST endpoints):
- `/enforcement/quality-at-risk` - QUAL_STATE_AT_RISK (PT-1)
- `/enforcement/quality-non-compliant` - QUAL_STATE_NON_COMPLIANT (PT-2/PT-4)
- `/enforcement/quality-compliant` - QUAL_STATE_COMPLIANT (PT-3/PT-5/PT-6)
- `/enforcement/qual-state-recovery` - QUAL_STATE_RECOVERY (PT-7)
- `/enforcement/evaluation-cycle-closed` - EVALUATION_CYCLE_CLOSED
- `/enforcement/ci-recovery-confirmed` - CI_RECOVERY_CONFIRMED
- `/enforcement/ci-exit-recommended` - CI_EXIT_RECOMMENDED (PENDING AMENDMENT)

**Read Access** (GET endpoints):
- `/enforcement/csp/{cspId}/posture` - Current posture (Ops only)
- `/enforcement/csp/{cspId}/history` - Paginated history (Ops only)

### Scheduled Processing

Timer-based processing (every 30 minutes):
- FPV investigation timeout check (P08 parameter)
- FPV evidence window check (P162 parameter)
- FPV appeal window check (P163 parameter)
- Evaluation cycle closure timeout check (P110 parameter)

## State Machine Logic

### Performance Track Transitions

| Transition | From | To | Trigger | Guard |
|---|---|---|---|---|
| PT-1 | CLEAR | PATTERN_WATCH | QUAL_STATE_AT_RISK | recovery_hold = false |
| PT-2 | PATTERN_WATCH | RESTRICTED | QUAL_STATE_NON_COMPLIANT | count >= P06 threshold |
| PT-3 | PATTERN_WATCH | CLEAR | QUAL_STATE_COMPLIANT | Always |
| PT-4 | RESTRICTED | PRE_EXIT | QUAL_STATE_NON_COMPLIANT | ciExitRecommended + count threshold |
| PT-5 | RESTRICTED | CLEAR | QUAL_STATE_COMPLIANT | Always |
| PT-6 | PRE_EXIT | CLEAR | QUAL_STATE_COMPLIANT | Always |
| PT-7 | ANY | HOLD | QUAL_STATE_RECOVERY | Sets recovery_hold flag |

### Integrity Track Transitions

| Transition | From | To | Trigger | Notes |
|---|---|---|---|---|
| IT-1 | FPV_CLEAR | FPV_FLAGGED | FPV event per EVS | Evidence evaluation |
| IT-2 | FPV_FLAGGED | FPV_SUSPENDED | EVS confirmation or P08 timeout | Auto-escalation |
| IT-3 | FPV_FLAGGED | FPV_CLEAR | Evidence insufficient + P162 timeout | Auto-clear |
| IT-4 | FPV_SUSPENDED | FPV_TERMINATED | CRITICAL severity or duration | Terminal state |
| IT-5 | FPV_SUSPENDED | FPV_CLEAR | Appeal reversal | Manual reversal |

### Posture Resolution Precedence

1. `FPV_TERMINATED` → `TERMINATED` (INTEGRITY dominant)
2. `FPV_SUSPENDED` → `SUSPENDED` (INTEGRITY dominant)
3. `FPV_FLAGGED` → `RESTRICTED` (INTEGRITY dominant)
4. `RESTRICTED/PRE_EXIT` + `FPV_CLEAR` → `RESTRICTED` (PERFORMANCE dominant)
5. Otherwise → `ACTIVE` (PERFORMANCE dominant)

## Database Schema

**Primary Table**: `enforcement_postures` (one row per CSP)
- All fields per build spec §3.3 exactly as specified
- Indexes for timer queries and performance optimization

**Supporting Tables**:
- `enforcement_tracks` - Evidence storage for FPV evaluation
- `enforcement_audit` - Comprehensive audit trail
- `processed_events` - Idempotency tracking
- `event_publication` - Spring Modulith outbox

## Configuration

Key parameters (injected from parameter service):
- P06: E02 threshold for PATTERN_WATCH → RESTRICTED (default: 3)
- P07: Additional windows for RESTRICTED → PRE_EXIT (default: 2)
- P08: FPV investigation timeout in days (default: 7)
- P110: Evaluation cycle closure timeout in hours (default: 6)
- P162: FPV evidence collection window in hours (default: 48)
- P163: FPV appeal window in hours (default: 72)

## Running the Service

### Prerequisites

- Java 21
- PostgreSQL 15+
- Redis (for routing registry)
- Docker (for development)

### Local Development

```bash
# Start dependencies
docker-compose up -d postgres redis

# Configure database
export DB_USERNAME=enforcement_user
export DB_PASSWORD=enforcement_password

# Run service
./mvnw spring-boot:run
```

### Testing

```bash
# Run all tests
./mvnw test

# Run integration tests only
./mvnw test -Dtest="*IntegrationTest"

# Run with test containers
./mvnw test -Dspring.profiles.active=test
```

## Compliance & Governance

This implementation strictly follows:

- **ES Build Spec v1.1 APPROVED** - Sole input per Agent Rule
- **CEF v2.0 DRAFT** - Execution patterns (namastack, Permit.io, Glue)
- **CLAUDE.md v2.0** - Code generation rules and discipline
- **Pattern 1-7** - Structural patterns from build spec §2D

### Pending Amendments

- `CI_EXIT_RECOMMENDED` event handler - routing not yet active
- `ENFORCEMENT_POSTURE_UPDATED` XS consumer verification pending

### Invariants Enforced

- INV-ENF-01: ES reacts only to Quality OS states
- INV-ENF-03: ES never executes routing/bonus/exit actions directly
- INV-ENF-08: FPV_TERMINATED is irreversible
- INV-ENF-09/10: Integrity consequences supersede performance
- INV-ENF-15: PRE_EXIT requires CI_EXIT_RECOMMENDED gate

## Monitoring

**Health Checks**:
- `/actuator/health` - Service health
- `/actuator/metrics` - Performance metrics

**Key Metrics**:
- Posture transition rates
- Event processing latency
- Timer execution frequency
- Database query performance

**Alerts**:
- Failed event processing
- Timer timeout exceeded
- Database connection issues
- Posture emission failures

## Security

- All inbound HTTP events validated by `ServiceAuthorizationFilter`
- Database credentials via environment variables
- Permit.io PDP authorization for cross-service calls
- No direct database access between services

## Event Emission Pattern

Events emitted via Spring `ApplicationEventPublisher`:

```java
// Spring Modulith intercepts and persists to event_publication table
eventPublisher.publishEvent(new EnforcementPostureUpdated(...));

// HttpRoutingPublisher reads from outbox after commit
// Validates payload against AWS Glue schema registry
// Routes to consumers per Redis routing registry
// Enforces Permit.io authorization
```

This ensures exactly-once delivery with transactional guarantees per CEF v2.0.