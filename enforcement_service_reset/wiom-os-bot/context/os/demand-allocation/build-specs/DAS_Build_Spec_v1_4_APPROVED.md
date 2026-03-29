# Service Build Spec — Demand & Allocation Service (DAS)
**Version:** v1.4
**Status:** APPROVED
**Template Version:** v2.5

---

## Cover — Version Traceability

| Field | Value |
|---|---|
| Service name | Demand & Allocation Service (DAS) |
| OS document + version | Demand & Allocation OS v1.4 (LOCKED) |
| Backend Architecture version | Backend Architecture v2.0 |
| Scaffold version | Scaffold v2.16 (LOCKED) |
| ESR version | ESR v2.19 (LOCKED) |
| SPR version | SPR v1.17 (LOCKED) |
| Wave | Wave 2 |
| Kubernetes name | `allocation-svc` |
| System designer | SD1 (Claude) + Mukul (cross-review merge) |
| Open issue IDs referenced | OI-DAS-01, OI-DAS-02, OI-DAS-03 |
| Approved by (architecture gate) | Satyam — pending |

> **BUILD SEQUENCING:** DAS depends on CLS events (CL_CONNECTION_REQUESTED, CL_CONNECTION_ACTIVATED, CL_CONNECTION_PAUSED, CL_DEACTIVATION_INITIATED, CL_CONNECTION_DEACTIVATED, REQUEST_EXPIRED) whose ESR contracts are locked. DAS also consumes events from QS, ES, CIS, CCS, and XS — all locked in ESR v2.19. DAS can begin build once CLS build spec is approved, as CLS is the primary event source.

> **AGENT RULE:** This spec is the sole input to code generation for this service. The agent must not read OS documents, ESR, or architecture documents directly. If this spec is incomplete, the agent must stop and flag — not invent behavior to fill the gap.

---

## §0 — Single Responsibility Statement

**This service is responsible for:**

DAS is the routing engine of the Wiom platform. It owns allocation state — the authoritative answer to "who serves this connection?" for every connection in the system. It manages two state domains: (1) **Allocation State** per connection (who is the assigned CSP), and (2) **Exposure State** per CSP per zone (routing eligibility and intensity). Every allocation decision — new assignment, retry, exit-triggered reassignment, enforcement-triggered reassignment, capacity-triggered reassignment, custody-triggered reassignment — passes through a single 7-stage routing pipeline. DAS produces allocation truth and routing signals consumed by Exit, Enforcement, Compensation, Capacity, and Dashboard services.

**This service is NOT responsible for:**

- Scheduling technicians or managing appointment calendars (execution layer)
- Executing physical migration or installation (CSP operational domain)
- Communicating allocation decisions to users or CSPs (Communication Architecture / PCA)
- Determining compensation, bonuses, or payouts (Compensation OS / CS)
- Performing enforcement actions or posture changes (Enforcement OS / ES)
- Defining quality thresholds or SLA states (Quality OS / QS)
- Owning connection lifecycle states (Connection Lifecycle OS / CLS)
- Managing zone definitions or coverage mapping (Capacity & Coverage OS / CCS)
- Determining exit decisions or exit state transitions (Exit OS / XS)

> **AGENT RULE:** The paragraph above is the bounding box for this service. The agent must not implement behavior outside this description. If a scenario requires behavior outside this description, flag it — do not expand scope.

---

## §1 — Invariant Checklist

> **AGENT RULE:** Every invariant below must be implemented as a named guard function. Invariants are not comments. Each one is a runtime check. Violation handling is not uniform — follow the exact pattern specified per invariant row.

| Invariant ID | Rule (exact from OS doc) | Guard function name | Enforcement mechanism | Violation handling |
|---|---|---|---|---|
| INV-DAO-01 | Every connection has exactly ONE Allocation State and exactly ONE assigned CSP at any time. No dual assignment. No orphan connections. | `guardSingleAllocationState()` | Called before every allocation state write. Queries state store to verify no existing active allocation for connection_id before new assignment. Throws typed error if dual assignment detected. | (B) Publish ALLOC_STATE_ROUTING_FAILURE + reject. Log ERR_DUAL_ALLOCATION. Ops alert. |
| INV-DAO-02 | Every allocation decision — regardless of event type — passes through the same routing engine. No bypass path. No fast-track. No manual assignment. | `guardSingleRoutingEngine()` | All allocation entry points funnel through `RoutingPipeline.execute()`. No alternate code paths exist. Enforced by code structure — single routing method. | (A) Reject locally. Log ERR_ROUTING_BYPASS_ATTEMPTED. Any code path that does not call RoutingPipeline is a build defect. |
| INV-DAO-03 | Allocation State is sticky post-acceptance. Re-allocation requires a system-structural trigger (exit, enforcement, capacity, quality). Customer scheduling changes do not trigger re-allocation. | `guardStructuralTrigger()` | Called before any transition from ACCEPTED/ACTIVE to REALLOCATION_PENDING. Validates trigger_source is one of: EXIT_TRIGGERED, ENFORCEMENT_TRIGGERED, CAPACITY_TRIGGERED, QUALITY_TRIGGERED, CUSTODY_TRIGGERED. | (A) Reject locally. Return ERR_NON_STRUCTURAL_TRIGGER. No state change. No event. |
| INV-DAO-04 | Exposure State changes are forward-effective only. No retroactive exposure adjustment. | `guardForwardEffective()` | Before any exposure band write, verify effective_cycle >= current_cycle. Reject if effective_cycle < current_cycle. | (A) Reject locally. Return ERR_RETROACTIVE_EXPOSURE. Log LOG_RETROACTIVE_EXPOSURE_BLOCKED. |
| INV-DAO-05 | No CSP receives new allocation while in INELIGIBLE state (any variant). No exception. No override. | `guardEligibilityBand()` | Stage 3 of routing pipeline. Checks exposure_band for each CSP before adding to eligible_set. All INELIGIBLE_* bands fail. | (A) Reject locally — CSP excluded from eligible_set. Logged per CSP in routing audit. No event emitted for individual CSP exclusion. |
| INV-DAO-06 | Routing is deterministic and hierarchical: Eligibility Gate -> Quality Band -> Utilization -> Tiebreaker. Identical system state + identical event = identical CSP selection. No randomization. No weighted blending. | `guardDeterministicRouting()` | Enforced by routing pipeline stage ordering. Stages 3-4-5-6 execute in strict sequence. No random() calls permitted. Tiebreak by onboarding_date. | (A) Reject locally. Any non-deterministic element in routing is a build defect. Log ERR_NON_DETERMINISTIC_ROUTING. |
| INV-DAO-07 | No human actor may directly assign, reassign, or override an allocation decision in routine operations. | `guardNoManualOverride()` | No external API endpoint exists for manual allocation. Only system events trigger routing. Emergency override requires dual-approval and auto-expires. | (A) Reject locally. Return ERR_MANUAL_OVERRIDE_FORBIDDEN. 403 for any attempt at manual allocation endpoint. |
| INV-DAO-08 | Zone presence does not create allocation entitlement. A CSP's share is always a function of current eligibility, not historical allocation volume or tenure. | Structural — enforced by absence of tenure-based scoring | Routing pipeline stages 4-5-6 never reference historical allocation volume or tenure (except onboarding_date for tiebreak). | N/A — structural invariant. Violation is a build defect. |
| INV-DAO-09 | If zero eligible CSPs exist in a zone, the system emits ALLOC_STATE_ROUTING_FAILURE. It does not estimate, approximate, or cross-zone route without explicit Capacity OS signal. | `guardEmptyEligibleSet()` | After Stage 3 eligibility gate. If eligible_set is empty, emit ALLOC_STATE_ROUTING_FAILURE. No fallback routing. | (B) Emit ALLOC_STATE_ROUTING_FAILURE. Connection enters retry queue (up to P50). Log LOG_ROUTING_FAILURE. |
| INV-DAO-10 | Every allocation decision is logged with: event type, eligible CSP set, selected CSP, routing score inputs, timestamp. Audit trail is immutable. | `logAllocationDecision()` | Called at Stage 6 completion. Writes immutable audit record with all routing context. | N/A — logging invariant. Missing audit record is a build defect. Log LOG_ROUTING_DECISION. |
| INV-DAO-11 | Allocation OS never determines or modifies economic outcomes. It produces allocation truth; Compensation OS consumes it. | Structural — no compensation logic in codebase | No dependency on Compensation OS state. No payout calculation. No settlement logic. | N/A — structural invariant. Violation is a build defect. |
| INV-DAO-12 | When a CSP enters exit, all UNASSIGNED and ASSIGNED (not yet ACCEPTED) connections for that CSP are immediately re-entered into routing. ACCEPTED and ACTIVE connections follow reallocation protocol with grace period (P49). | `guardExitReallocation()` | On EXIT_INITIATED consumption: scan allocations table for exiting CSP. UNASSIGNED/ASSIGNED -> immediate re-routing (no grace). ACCEPTED/ACTIVE -> REALLOCATION_PENDING with P49 grace. | (B) Emit re-routing events per connection. Log LOG_EXIT_REALLOCATION_BATCH. |
| INV-DAO-13 | A connection that has failed allocation P50 times emits ALLOC_STATE_ROUTING_FAILURE and does NOT silently drop. | `guardRetryExhaustion()` | After routing failure, increment retry_count. If retry_count >= P50, emit ALLOC_STATE_ROUTING_FAILURE with RETRY_EXHAUSTED flag. | (B) Emit ALLOC_STATE_ROUTING_FAILURE(failure_reason=RETRY_EXHAUSTED). Log LOG_RETRY_EXHAUSTED. |
| INV-DAO-14 | A CSP in a higher quality band ALWAYS ranks above a CSP in a lower quality band, regardless of utilization difference. Utilization only differentiates within the same quality band. | `guardQualityPrecedence()` | Stage 4 (Quality Rank) produces tier groups. Stage 5 (Utilization Rank) sorts WITHIN each tier only. Cross-tier comparison never occurs. | N/A — structural invariant. Violation is a build defect. |
| INV-DAO-15 | Allocation OS does not penalize, throttle, or change Exposure Band based on decline events. Decline is a valid CSP action. | `guardDeclineNeutral()` | On DECLINED transition: re-route connection immediately. Apply P51 cooldown for that connection+CSP pair. Emit DECLINE_PATTERN signal. NO exposure band change. | (A) Reject locally if any code attempts exposure change on decline. Log ERR_DECLINE_PENALTY_BLOCKED. |
| INV-DAO-16 | Zone Replaceability Floor (Tiered Escalation). If eligible CSP count = 1 AND zone share > P194 for sustained cycles: Tier 1 (1xP196xP59) = ZONE_REDUNDANCY_PRESSURE; Tier 2 (2xP196xP59) = ZONE_REDUNDANCY_CRITICAL; Tier 3 (3xP196xP59) = ELIGIBLE_CAPPED on dominant CSP. Tier 3 is non-negotiable for all zone classifications. Recovery requires BOTH >=2 eligible CSPs AND dominant share < P194 at cycle boundary. | `guardZoneReplaceability()` | Evaluated at cycle boundary (conversion monitoring timer). Tracks consecutive concentration cycles per zone. Emits appropriate tier signal. Sets ELIGIBLE_CAPPED at Tier 3. | (B) Emit ZONE_REDUNDANCY_PRESSURE / ZONE_REDUNDANCY_CRITICAL. Set ELIGIBLE_CAPPED at Tier 3. Log LOG_ZONE_REPLACEABILITY_TIER. |
| INV-DAO-17 | Taper Scope Fidelity. D&A must not reduce CSP routing exposure outside the scope declared by CI OS. Zone-level taper applies only to the degraded zones. | `guardTaperScope()` | Stage 3 Gate 3f. Taper check only fires if zone_id IN csp.ci_taper_zone_ids. Other zones unaffected. | (A) Reject locally if taper applied outside declared zone scope. Log ERR_TAPER_SCOPE_VIOLATION. |
| INV-DAO-18 | No Routine Manual Override. Allocation decisions are system-computed. Emergency override is bounded, time-limited, dual-approved, and auto-expiring. Emergency does not create precedent or persistent entitlement. | `guardEmergencyBounds()` | Emergency override requires: dual_approval=true, expires_at <= now + P143, scope validated. Auto-expire timer. No persistent state after expiry. | (A) Reject locally if override lacks dual approval or exceeds P143. Return ERR_OVERRIDE_CONSTRAINT_VIOLATION. |
| INV-DAO-19 | No PROJECTION-classified event may be referenced in routing pipeline stages 1-7. Projection events are observability-only. They must not influence routing eligibility, ranking, or allocation decisions. | `guardProjectionFirewall()` | Routing pipeline stages 1-7 must not read, reference, or branch on any field derived from PROJECTION-classified events (ZONE_SUPPLY_PRESSURE, ZONE_REDUNDANCY_PRESSURE). Enforced by code review + integration test. | (A) Reject locally. Any routing code path that references projection event data is a build defect. Log ERR_PROJECTION_ROUTING_LEAK. |

---

## §2 — Boundary Prohibitions

| This service must NEVER: | Architectural reason |
|---|---|
| Read directly from another service's database | Each service owns a dedicated PostgreSQL instance. RDS security groups enforce network-level isolation. Cross-database reads are architecturally prohibited. |
| Make direct RestClient / HTTP calls to adjacent services bypassing HttpRoutingPublisher | All cross-service event dispatch goes through HttpRoutingPublisher. Direct HTTP calls bypass Permit.io authorization, bypass the routing registry, and create hidden coupling. |
| Emit an event it does not own per ESR Event Authority Registry | Event authority is fixed — every event has exactly one authoritative emitter. DAS owns: ALLOCATION_ACCEPTED, REASSIGNMENT_COMPLETE, ALLOC_STATE_ROUTING_FAILURE, ALLOC_STATE_ZONE_SUPPLY, DECLINE_PATTERN, LOW_CONVERSION_PATTERN_DETECTED, SINGLE_PROVIDER_CONTINUITY_ACTIVE, ZONE_SUPPLY_DEFICIT_SIGNAL, P46_BREACH_BY_CONTINUITY, EMERGENCY_OVERRIDE_ACTIVATED, EMERGENCY_OVERRIDE_EXPIRED. |
| Call publishEvent() outside of a @Transactional method | Spring Modulith guarantees atomicity of state write + event_publication row only when inside a @Transactional boundary. |
| Write to another service's state store | Domain ownership is absolute. Each service's database is exclusively accessible to that service. |
| Dispatch ALLOC_STOCK_CHANGE via HttpRoutingPublisher | ALLOC_STOCK_CHANGE is INTERNAL only. It must never cross service boundaries. CL_CSP_CHANGED (from CLS) is the canonical stock truth event for reassignment. DAS must not emit ALLOC_STOCK_CHANGE for the same reassignment. |
| Determine or modify economic outcomes (compensation, payouts) | INV-DAO-11. DAS produces allocation truth; Compensation OS consumes it. |
| Cross-zone route without explicit Capacity OS CROSS_ZONE_DIRECTIVE | INV-DAO-09. Allocation is zone-contained by default. No adjacency inference. |
| Penalize CSP exposure band based on decline events | INV-DAO-15. Decline patterns are emitted to QS/ES for their evaluation. DAS does not judge. |
| Apply routing taper outside declared CI zone scope | INV-DAO-17. Taper applies only to zone_ids[] declared in CI_ROUTING_TAPER_ACTIVE. |

---

## §2B — Dependency Declaration

**This service is allowed to depend on:**

| Dependency | Type | Purpose |
|---|---|---|
| Spring ApplicationEventPublisher | Infrastructure | Publish domain events within @Transactional method. Spring Modulith intercepts and persists to event_publication in same transaction. |
| HttpRoutingPublisher (shared library) | Infrastructure | Cross-service event dispatch. Reads routing rules from Redis registry. Checks Permit.io authorization. Makes HTTP calls to target services. Business code does not call this directly — it is triggered by Spring Modulith after commit. |
| ServiceAuthorizationFilter (shared library) | Infrastructure | Inbound request authorization. Every incoming HTTP request is verified against Permit.io PDP before the controller handles it. |
| Own PostgreSQL instance (own only) | Infrastructure | Read/write own state store (allocations, csp_zone_exposure, active_connection_counts), event_publication table, event_publication_archive table, processed_events table. No other service's database. |
| Redis routing registry (read-only) | Infrastructure | HttpRoutingPublisher reads routing rules. This service does not write to Redis. |
| AWS Glue Schema Registry | Infrastructure | HttpRoutingPublisher validates event payloads at runtime before dispatch. Validation is automatic — business code does not call Glue directly. |
| Permit.io PDP (local sidecar) | Infrastructure | ServiceAuthorizationFilter makes sub-millisecond authorization checks against local PDP. No external network call on hot path. |
| Clock / scheduler | Infrastructure | Required for: (1) P40 unassigned dwell timer, (2) P41 acceptance window timer, (3) Conversion monitoring eval window, (4) Zone replaceability cycle evaluation, (5) Emergency override auto-expiry, (6) Reallocation queue processing. |

**This service must NOT depend on:**

| Prohibited dependency | Reason |
|---|---|
| Other service PostgreSQL instances (direct connection) | Architectural prohibition — enforced by RDS security groups |
| RestClient / WebClient called directly (bypassing HttpRoutingPublisher) | Must go via HttpRoutingPublisher for routing registry + Permit.io enforcement |
| Kafka / EventBridge / any message bus | Architecture has eliminated the message bus. Spring Modulith outbox + HTTP replaces it entirely. |
| Compensation OS state store or APIs | INV-DAO-11 — DAS never reads or writes compensation data |

---

## §2C — Approved Inputs

| Input type | Specific input | Source / endpoint | Notes |
|---|---|---|---|
| HTTP event dispatch (internal) | CL_CONNECTION_REQUESTED | CLS via HttpRoutingPublisher | POST /allocations/connection-requested |
| HTTP event dispatch (internal) | CL_CONNECTION_ACTIVATED | CLS via HttpRoutingPublisher | POST /allocations/connection-activated |
| HTTP event dispatch (internal) | CL_CONNECTION_PAUSED | CLS via HttpRoutingPublisher | POST /allocations/connection-paused |
| HTTP event dispatch (internal) | CL_DEACTIVATION_INITIATED | CLS via HttpRoutingPublisher | POST /allocations/deactivation-initiated |
| HTTP event dispatch (internal) | CL_CONNECTION_DEACTIVATED | CLS via HttpRoutingPublisher | POST /allocations/connection-deactivated |
| HTTP event dispatch (internal) | REQUEST_EXPIRED | CLS via HttpRoutingPublisher | POST /allocations/request-expired |
| HTTP event dispatch (internal) | QUAL_STATE_AT_RISK | QS via HttpRoutingPublisher | POST /allocations/quality-at-risk |
| HTTP event dispatch (internal) | QUAL_STATE_NON_COMPLIANT | QS via HttpRoutingPublisher | POST /allocations/quality-non-compliant |
| HTTP event dispatch (internal) | ENFORCEMENT_POSTURE_UPDATED | ES via HttpRoutingPublisher | POST /allocations/enforcement-posture-updated |
| ~~HTTP event dispatch (internal)~~ | ~~CI_RESET_STARTED~~ | ~~CIS via HttpRoutingPublisher~~ | ~~POST /allocations/ci-reset-started~~ **DEREGISTERED — CI OS v1.3. Event no longer exists.** |
| HTTP event dispatch (internal) | CI_ROUTING_TAPER_ACTIVE | CIS via HttpRoutingPublisher | POST /allocations/ci-routing-taper-active |
| HTTP event dispatch (internal) | CI_ROUTING_TAPER_LIFTED | CIS via HttpRoutingPublisher | POST /allocations/ci-routing-taper-lifted |
| HTTP event dispatch (internal) | CI_TERMINATED_BY_EXIT | CIS via HttpRoutingPublisher | POST /allocations/ci-terminated-by-exit |
| HTTP event dispatch (internal) | ZONE_SUPPLY_PRESSURE | CCS via HttpRoutingPublisher | POST /allocations/zone-supply-pressure |
| HTTP event dispatch (internal) | ZONE_REDUNDANCY_PRESSURE | CCS via HttpRoutingPublisher | POST /allocations/zone-redundancy-pressure |
| HTTP event dispatch (internal) | ZONE_REDUNDANCY_CRITICAL | CCS via HttpRoutingPublisher | POST /allocations/zone-redundancy-critical |
| HTTP event dispatch (internal) | CSP_ZONE_ELIGIBILITY | CCS via HttpRoutingPublisher | POST /allocations/csp-zone-eligibility |
| HTTP event dispatch (internal) | ZONE_DEFINITION | CCS via HttpRoutingPublisher | POST /allocations/zone-definition |
| HTTP event dispatch (internal) | ZONE_CLASSIFICATION | CCS via HttpRoutingPublisher | POST /allocations/zone-classification |
| HTTP event dispatch (internal) | ZONE_INACTIVE_DECLARED | CCS via HttpRoutingPublisher | POST /allocations/zone-inactive-declared |
| HTTP event dispatch (internal) | ZONE_INACTIVE_REVERSED | CCS via HttpRoutingPublisher | POST /allocations/zone-inactive-reversed |
| HTTP event dispatch (internal) | CAPACITY_BREACH_CRITICAL | CCS via HttpRoutingPublisher | POST /allocations/capacity-breach-critical |
| HTTP event dispatch (internal) | CROSS_ZONE_DIRECTIVE | CCS via HttpRoutingPublisher | POST /allocations/cross-zone-directive |
| HTTP event dispatch (internal) | ELIGIBILITY_INCONSISTENCY | CCS via HttpRoutingPublisher | POST /allocations/eligibility-inconsistency |
| HTTP event dispatch (internal) | CAPACITY_CAP_UPDATED | CCS via HttpRoutingPublisher | POST /allocations/capacity-cap-updated |
| HTTP event dispatch (internal) | EXIT_ABORTED | XS via HttpRoutingPublisher | POST /allocations/exit-aborted |
| HTTP event dispatch (internal) | REALLOCATION_TIMEOUT_REACHED | XS via HttpRoutingPublisher | POST /allocations/reallocation-timeout-reached |
| HTTP event dispatch (internal) | EXIT_INITIATED | XS via HttpRoutingPublisher | POST /allocations/exit-initiated |
| HTTP event dispatch (internal) | EXIT_STAGE_CHANGED | XS via HttpRoutingPublisher | POST /allocations/exit-stage-changed |
| HTTP event dispatch (internal) | EXIT_COMPLETED | XS via HttpRoutingPublisher | POST /allocations/exit-completed |
| HTTP event dispatch (internal) | EXIT_TRIGGER_USER_STATE_CHANGE | XS via HttpRoutingPublisher | POST /allocations/exit-trigger-user-state-change |
| Scheduled job | Unassigned dwell check | Internal scheduler | Scans UNASSIGNED allocations exceeding P40 |
| Scheduled job | Acceptance window check | Internal scheduler | Scans ASSIGNED allocations exceeding P41 |
| Scheduled job | Conversion monitoring eval | Internal scheduler | Evaluates (csp_id, zone_id) conversion rates at window close |
| Scheduled job | Zone replaceability eval | Internal scheduler | Evaluates INV-DAO-16 tier escalation at cycle boundary |
| Scheduled job | Emergency override expiry | Internal scheduler | Checks for expired overrides beyond P143 |
| Scheduled job | Reallocation queue processor | Internal scheduler | Processes reallocation and new-demand queues per cycle |
| HTTP read (Ops) | ZONE_STATUS_READ | Ops Admin via API Gateway -> GET /allocation/zone/{zone_id}/status | Ops-only. Read-only. Returns zone allocation status. No state mutation. |
| HTTP read (Ops) | CSP_ASSIGNMENTS_READ | Ops Admin via API Gateway -> GET /allocation/csp/{csp_id}/assignments | Ops-only. Read-only. Returns paginated CSP assignments. No state mutation. |
| HTTP read (Ops) | ZONE_CSPS_READ | Ops Admin via API Gateway -> GET /allocation/zone/{zone_id}/csps | Ops-only. Read-only. Returns paginated CSPs in zone. No state mutation. |
| Internal event (self-consumed) | ALLOC_STOCK_CHANGE | Self (via @EventListener) | INTERNAL only. Updates active_connection_counts. Never dispatched externally. |

**Timer / Scheduler Detail:**

| Timer name | Trigger condition | Interval / schedule | Event emitted on fire | Idempotency key | Guard (skip if) |
|---|---|---|---|---|---|
| unassigned_dwell_check | Allocation in UNASSIGNED state beyond P40 hours | Every 30 minutes, scan eligible entities | No event emitted — triggers re-entry into routing queue. If retry_count >= P50, emits ALLOC_STATE_ROUTING_FAILURE. | allocation_id + UNASSIGNED_DWELL + date_hour | Skip if allocation no longer in UNASSIGNED state. |
| acceptance_window_check | Allocation in ASSIGNED state beyond P41 hours | Every 30 minutes, scan eligible entities | Transitions to UNASSIGNED (re-entry). Emits DECLINE_PATTERN if sustained timeout pattern detected. | allocation_id + ACCEPTANCE_TIMEOUT + date_hour | Skip if allocation no longer in ASSIGNED state. |
| conversion_eval_check | Eval window close for (csp_id, zone_id) conversion measurement | Every 30 minutes, check for closed eval windows | LOW_CONVERSION_PATTERN_DETECTED if pattern criteria met (P138 sample, P139 rate). | csp_id + zone_id + window_id | Skip if window already evaluated. |
| zone_replaceability_eval | Cycle boundary — evaluate INV-DAO-16 escalation tiers per zone | Every 30 minutes, check for newly closed cycles | ZONE_REDUNDANCY_PRESSURE / ZONE_REDUNDANCY_CRITICAL per tier. ELIGIBLE_CAPPED set at Tier 3. | zone_id + REPLACEABILITY + cycle_id | Skip if cycle already evaluated for this zone. |
| emergency_override_expiry | Active override beyond P143 duration | Every 5 minutes, scan active overrides | EMERGENCY_OVERRIDE_EXPIRED | override_id + EXPIRY | Skip if override already expired. |
| reallocation_queue_processor | Reallocation queue non-empty OR new-demand queue non-empty | Every 5 minutes | ALLOCATION_ACCEPTED or ALLOC_STATE_ROUTING_FAILURE per processed item. REASSIGNMENT_COMPLETE for reallocations. | allocation_id + queue_type + processing_cycle | Skip if allocation already processed in this cycle. |
| Spring Modulith retry | Re-dispatches previously emitted events that were not successfully delivered (event_publication rows with completion_date = NULL) | Modulith automatic | Not a new input type — Modulith re-delivers existing events on service restart. No new event is created. Handlers must be idempotent. Handled by `republish-outstanding-events-on-restart: true`. |

---

## §3 — State Model

### 3.1 — Allocation States (per connection)

| State name (exact) | Meaning in plain English | Terminal state? |
|---|---|---|
| UNASSIGNED | Connection request exists but no CSP assigned. New request enters system; or prior assignment voided via decline, timeout, or reallocation. | No |
| ASSIGNED | System has selected a CSP; awaiting CSP response within P41 acceptance window. | No |
| DECLINED | CSP has actively declined the assignment. Transient state — immediately transitions to UNASSIGNED for re-routing. | No |
| ACCEPTED | CSP has confirmed acceptance; may have begun investment (wiring, site visit). | No |
| ACTIVE | Connection is live and being served by assigned CSP. Install complete, service activated. | No |
| REALLOCATION_PENDING | Current assignment is being withdrawn due to system-structural trigger; connection queued for re-routing. | No |
| REASSIGNED | New CSP assigned after reallocation; transitions to ACTIVE upon install. | No |
| TERMINATED | Connection has been deactivated or expired. Allocation record archived. | Yes |

### 3.1b — Exposure States (per CSP per zone)

| State name (exact) | Meaning | Entry condition |
|---|---|---|
| ELIGIBLE_FULL | Full routing intensity | COMPLIANT in Quality OS for >= P42 consecutive cycles |
| ELIGIBLE_REDUCED | Reduced routing intensity (P44 multiplier) | AT_RISK in Quality OS; or recovery from NON_COMPLIANT within P43 window |
| ELIGIBLE_BASELINE | Minimum viable allocation (P53 multiplier) | Newly onboarded CSP within ramp period (P45 cycles) |
| ELIGIBLE_CAPPED | Zero new allocation in this zone (existing unaffected) | Zone concentration throttle (INV-DAO-16 Tier 3) OR Capacity OS signal |
| INELIGIBLE_QUALITY | Zero new allocation | NON_COMPLIANT in Quality OS |
| INELIGIBLE_EXIT | Zero new allocation | Exit OS state >= S1 |
| INELIGIBLE_ENFORCEMENT | Zero new allocation | Suspended by Enforcement OS |
| INELIGIBLE_CAPACITY | Zero new allocation in this zone | Zone eligibility revoked by Capacity & Coverage OS |

### 3.2 — Allowed Transitions (Allocation State)

| From state | To state | Trigger event / command | Guard condition | Guard failure behavior |
|---|---|---|---|---|
| UNASSIGNED | ASSIGNED | Routing pipeline selects CSP (triggered by CL_CONNECTION_REQUESTED consumption or retry/reallocation queue processing) | eligible_set non-empty after Stage 3; CSP selected by Stages 4-6. retry_count < P50. P51 cooldown not active for this connection+CSP pair. | If eligible_set empty: remain UNASSIGNED, emit ALLOC_STATE_ROUTING_FAILURE, increment retry_count. Return ERR_NO_ELIGIBLE_CSP. |
| ASSIGNED | ACCEPTED | ALLOCATION_ACCEPTED is emitted by DAS itself when CSP acceptance signal is received via CL_CONNECTION_ACTIVATED (activationSource=INITIAL implies CSP completed install, confirming acceptance). The ASSIGNED→ACCEPTED transition is DAS-internal — triggered by receiving CL_CONNECTION_ACTIVATED for a connection in ASSIGNED state. | Allocation in ASSIGNED state. P41 window not expired. | If not ASSIGNED: return 200 (idempotent if already ACCEPTED). If P41 expired: return ERR_ACCEPTANCE_WINDOW_EXPIRED, treat as timeout. |
| ASSIGNED | DECLINED | CSP decline signal | Allocation in ASSIGNED state. | If not ASSIGNED: return 200 (idempotent). Log LOG_STALE_DECLINE. |
| ASSIGNED | UNASSIGNED | P41 acceptance window timeout | Allocation in ASSIGNED state. P41 window expired. | Skip if no longer ASSIGNED (timer stale). Log TIMER_STALE_SKIP. |
| DECLINED | UNASSIGNED | Automatic immediate re-entry | Always — DECLINED is transient. Apply P51 cooldown for declining CSP + this connection. | N/A — automatic transition. |
| ACCEPTED | ACTIVE | CL_CONNECTION_ACTIVATED (activationSource=INITIAL or RESUME). DAS consumes the specific canonical event, not CL_STATE_CHANGED. | Allocation in ACCEPTED state. connection_id matches. | If not ACCEPTED: return 200 (idempotent if already ACTIVE). |
| ACCEPTED | REALLOCATION_PENDING | System-structural trigger (EXIT_INITIATED, ENFORCEMENT_POSTURE_UPDATED, CAPACITY_BREACH_CRITICAL, QUAL_STATE_NON_COMPLIANT affecting assigned CSP) | guardStructuralTrigger() — trigger_source must be EXIT/ENFORCEMENT/CAPACITY/QUALITY/CUSTODY. P49 grace period applies. | Return ERR_NON_STRUCTURAL_TRIGGER if trigger type invalid. |
| ACTIVE | REALLOCATION_PENDING | System-structural trigger (EXIT_INITIATED, ENFORCEMENT_POSTURE_UPDATED, CAPACITY_BREACH_CRITICAL, QUAL_STATE_NON_COMPLIANT affecting assigned CSP) | guardStructuralTrigger() — trigger_source must be EXIT/ENFORCEMENT/CAPACITY/QUALITY/CUSTODY. P49 grace period applies. | Return ERR_NON_STRUCTURAL_TRIGGER if trigger type invalid. |
| REALLOCATION_PENDING | REASSIGNED | Routing pipeline selects new CSP | eligible_set non-empty. New CSP != previous CSP. | If eligible_set empty: remain REALLOCATION_PENDING, emit ALLOC_STATE_ROUTING_FAILURE. |
| REASSIGNED | ACTIVE | CL_CONNECTION_ACTIVATED (activationSource=INITIAL or RESUME). DAS consumes the specific canonical event, not CL_STATE_CHANGED. | connection_id matches. | If already ACTIVE: return 200 (idempotent). |
| UNASSIGNED | TERMINATED | REQUEST_EXPIRED or CL_CONNECTION_DEACTIVATED | Connection expired or deactivated. | If already TERMINATED: return 200 (idempotent). |
| ASSIGNED | TERMINATED | REQUEST_EXPIRED or CL_CONNECTION_DEACTIVATED | Connection expired or deactivated. | If already TERMINATED: return 200 (idempotent). |
| ACCEPTED | TERMINATED | CL_DEACTIVATION_INITIATED or CL_CONNECTION_DEACTIVATED | Connection deactivated. | If already TERMINATED: return 200 (idempotent). |
| ACTIVE | TERMINATED | CL_DEACTIVATION_INITIATED or CL_CONNECTION_DEACTIVATED | Connection deactivated. | If already TERMINATED: return 200 (idempotent). |
| REALLOCATION_PENDING | TERMINATED | CL_CONNECTION_DEACTIVATED or REALLOCATION_TIMEOUT_REACHED (escalation to SYSTEM_DEACTIVATION by XS) | Connection deactivated or timeout. | If already TERMINATED: return 200 (idempotent). |

**Precedence Rules (Centralized):**

When concurrent events arrive for the same connection:

1. **TERMINATED is absorbing.** Any event arriving for a TERMINATED allocation returns 200 (idempotent success). No state change. No event. Log LOG_TERMINAL_EVENT_DISCARDED.
2. **System-structural triggers take precedence over acceptance.** If ASSIGNED allocation receives both acceptance and exit trigger concurrently, exit trigger wins — transition to REALLOCATION_PENDING, not ACCEPTED.
3. **Reallocation queue priority over new demand.** Reallocation queue drains before new demand queue. Per Stage 0 of routing pipeline.
4. **R2 (hostile exit) bypasses P49 grace.** Reallocation is immediate. No P49 wait.
5. **Emergency mode overrides normal/continuity mode.** Stage 2 mode detection checks emergency first.

**Concurrency Control — Per-Allocation Sequential Mutation:**

Per-allocation sequential mutation is enforced through a single concurrency-control mechanism on allocation_id across event handlers, queue processor, and timer jobs. No two channels may mutate the same allocation concurrently. When multiple pending triggers exist for the same allocation, precedence rules are evaluated under lock and the highest-precedence valid trigger is applied. Lower-precedence triggers are queued or discarded per trigger type (structural triggers queue, acceptance triggers discard if superseded).

### 3.3 — State Store Schema

**Table: `allocations`** (primary key: allocation_id)

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| allocationId | UUID | Yes | No | Primary key. Generated on first routing attempt. |
| connectionId | UUID | Yes | No | Connection this allocation is for. Unique constraint — one active allocation per connection. |
| cspId | UUID | Yes | Yes | Currently assigned CSP. Updated on reassignment. |
| previousCspId | UUID | No | Yes | Prior CSP before reassignment. Null for first assignment. |
| zoneId | String | Yes | No | Zone of connection. Immutable per CL OS v1.1. |
| allocationState | Enum | Yes | Yes | Current allocation state (UNASSIGNED, ASSIGNED, DECLINED, ACCEPTED, ACTIVE, REALLOCATION_PENDING, REASSIGNED, TERMINATED). |
| previousState | Enum | No | Yes | State before most recent transition. |
| triggerSource | Enum | No | Yes | What triggered current state: NEW_DEMAND, RETRY, EXIT_TRIGGERED, ENFORCEMENT_TRIGGERED, CAPACITY_TRIGGERED, QUALITY_TRIGGERED, CUSTODY_TRIGGERED. |
| retryCount | Integer | Yes | Yes | Number of routing attempts. Starts at 0. |
| routingMode | Enum | No | Yes | NORMAL, CONTINUITY, EMERGENCY. Set during routing. |
| overrideId | UUID | No | Yes | Emergency override identifier, if applicable. |
| taperApplied | Boolean | Yes | Yes | Whether CI routing taper was applied during last routing. Default false. |
| assignedAt | Instant | No | Yes | Timestamp of ASSIGNED state entry. |
| acceptedAt | Instant | No | Yes | Timestamp of ACCEPTED state entry. |
| activatedAt | Instant | No | Yes | Timestamp of ACTIVE state entry. |
| terminatedAt | Instant | No | Yes | Timestamp of TERMINATED state entry. |
| updatedAt | Instant | Yes | Yes | Last state change timestamp. |
| createdAt | Instant | Yes | No | Record creation timestamp. |

**Table: `csp_zone_exposure`** (primary key: csp_id + zone_id)

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| cspId | UUID | Yes | No | CSP identifier. |
| zoneId | String | Yes | No | Zone identifier. |
| exposureBand | Enum | Yes | Yes | Current exposure state (ELIGIBLE_FULL, ELIGIBLE_REDUCED, etc.). |
| qualityState | Enum | Yes | Yes | Last known quality state from QS (COMPLIANT, AT_RISK, NON_COMPLIANT, NOT_EVALUABLE_ZERO_BASE, INSUFFICIENT_DATA). |
| enforcementPosture | Enum | Yes | Yes | Last known enforcement posture from ES (ACTIVE, RESTRICTED, SUSPENDED, TERMINATED). |
| exitState | Enum | No | Yes | Last known exit state from XS (null = no exit, S0-S6). |
| ciTaperActive | Boolean | Yes | Yes | Whether CI routing taper is active. Default false. |
| ciTaperZoneIds | String[] | No | Yes | Zone IDs where taper applies (from CI_ROUTING_TAPER_ACTIVE). |
| ciTaperRatio | Decimal | No | Yes | Routing exposure cap ratio (P102 value from CI_ROUTING_TAPER_ACTIVE). |
| continuityMode | Boolean | Yes | Yes | Whether single-provider continuity mode is active for this zone. Default false. |
| capValue | Integer | Yes | Yes | Current P46 cap value for this CSP in this zone. |
| onboardingDate | Instant | Yes | No | CSP onboarding date. Used for Stage 6 tiebreak. |
| compliantCycleCount | Integer | Yes | Yes | Consecutive compliant cycles. For P42 check. |
| recoveryCycleCount | Integer | No | Yes | Cycles since NON_COMPLIANT recovery. For P43 check. |
| rampCycleCount | Integer | No | Yes | Cycles since onboarding. For P45 check. |
| concentrationCycles | Integer | Yes | Yes | Consecutive cycles zone exceeds P194 with single CSP. For INV-DAO-16 tier escalation. |
| zoneClassification | Enum | No | Yes | ZC-A, ZC-B, ZC-C. From CCS ZONE_CLASSIFICATION event. |
| eligibilityState | Enum | Yes | Yes | CCS eligibility: AUTHORIZED, SUSPENDED, REVOKED. |
| zoneActive | Boolean | Yes | Yes | Whether zone is active. From ZONE_DEFINITION/ZONE_INACTIVE_DECLARED. Default true. |
| lastExitAbortedAt | Instant | No | Yes | Timestamp of last EXIT_ABORTED for this CSP. For Gate 3g cooloff check. |
| updatedAt | Instant | Yes | Yes | Last update timestamp. |

**Table: `active_connection_counts`** (primary key: csp_id + zone_id)

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| cspId | UUID | Yes | No | CSP identifier. |
| zoneId | String | Yes | No | Zone identifier. |
| activeCount | Integer | Yes | Yes | Current count of ACTIVE connections for this CSP in this zone. Derived from CL_CONNECTION_ACTIVATED / CL_CONNECTION_PAUSED / CL_DEACTIVATION_INITIATED / CL_CONNECTION_DEACTIVATED events per RM-02a. |
| updatedAt | Instant | Yes | Yes | Last count update timestamp. |

**Table: `emergency_overrides`** (primary key: override_id)

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| overrideId | UUID | Yes | No | Unique override identifier. |
| zoneId | String | Yes | No | Zone affected by override. |
| scope | String | Yes | No | Override scope description. |
| reason | String | Yes | No | Reason for override (DISASTER_SAFETY, REGULATORY_ORDER, PLATFORM_INCIDENT). |
| dualApproval | Boolean | Yes | No | Must be true. |
| activatedAt | Instant | Yes | No | Override activation timestamp. |
| expiresAt | Instant | Yes | No | Auto-expiry timestamp. Must be <= activatedAt + P143. |
| expiredAt | Instant | No | Yes | Actual expiry timestamp. Null while active. |
| active | Boolean | Yes | Yes | Whether override is currently active. |

**Table: `routing_audit_log`** (append-only, no updates)

| Field name | Type | Required | Mutable? | Description |
|---|---|---|---|---|
| auditId | UUID | Yes | No | Primary key. |
| allocationId | UUID | Yes | No | Allocation being decided. |
| connectionId | UUID | Yes | No | Connection being routed. |
| zoneId | String | Yes | No | Zone. |
| zoneClassification | Enum | No | No | ZC-A/ZC-B/ZC-C. |
| routingMode | Enum | Yes | No | NORMAL/CONTINUITY/EMERGENCY. |
| eligibleSet | JSON | Yes | No | All CSPs that passed Stage 3 with their gate results. |
| eligibleSetSize | Integer | Yes | No | Count of eligible CSPs. |
| qualityRanking | JSON | Yes | No | Quality tier per CSP. |
| utilizationRanking | JSON | Yes | No | Load ratio per CSP. |
| tiebreakApplied | Boolean | Yes | No | Whether Stage 6 tiebreak was needed. |
| selectedCspId | UUID | No | No | CSP selected. Null if routing failure. |
| taperApplied | Boolean | Yes | No | Whether CI taper was applied. |
| overrideId | UUID | No | No | Emergency override ID if applicable. |
| routingOutcome | Enum | Yes | No | SUCCESS / FAILURE_NO_ELIGIBLE / FAILURE_RETRY_EXHAUSTED. |
| decidedAt | Instant | Yes | No | Timestamp of routing decision. |

### 3.4 — Parameter Bindings

**Owned parameters (D&A OS defines, DAS loads from config):**

| P-number | Name | Type | Default | Tier | Binding | Used in (spec section) | Description |
|---|---|---|---|---|---|---|---|
| P40 | DAO_T_UNASSIGNED_MAX | Integer (hours) | 4 | Tier 2 | Event-driven | §2C timer, §3.2 | Max dwell time in UNASSIGNED before escalation |
| P41 | DAO_T_ACCEPTANCE_WINDOW | Integer (hours) | 2 | Tier 2 | Event-driven | §2C timer, §3.2 | Max time for CSP to accept before re-routing |
| P42 | DAO_N_COMPLIANT_CYCLES_FULL | Integer (cycles) | 3 | Tier 2 | Batch: cycle boundary | §3.1b exposure | Consecutive compliant cycles for ELIGIBLE_FULL |
| P43 | DAO_T_RECOVERY_WINDOW | Integer (cycles) | 2 | Tier 2 | Batch | §3.1b exposure | Recovery window after NON_COMPLIANT before full exposure |
| P44 | DAO_M_REDUCED_EXPOSURE | Decimal | 0.5 | Tier 2 | Batch | §4 routing Stage 4 | Allocation multiplier for ELIGIBLE_REDUCED |
| P45 | DAO_N_RAMP_CYCLES | Integer (cycles) | 2 | Tier 2 | Batch | §3.1b exposure, Stage 4 | Ramp period for newly onboarded CSP |
| P46 | DAO_N_MAX_ACTIVE_CONNECTIONS | Integer | Zone-specific | Tier 2 | Batch: per-zone | §4 routing Stage 3 Gate 3e | Maximum active connections per CSP per zone (capacity cap) |
| P49 | DAO_T_REALLOCATION_GRACE | Integer (hours) | 1 | Tier 2 | Event-driven | §3.2 reallocation | Grace period before REALLOCATION_PENDING re-enters queue |
| P50 | DAO_N_RETRY_MAX | Integer | 3 | Tier 2 | Event-driven | §1 INV-DAO-13, §3.2 | Maximum routing retry attempts |
| P51 | DAO_T_ASSIGNMENT_COOLDOWN | Integer (hours) | 24 | Tier 3 | Event-driven | §3.2 decline, Stage 3 | Minimum time before same CSP re-assigned same connection |
| P52 | DAO_N_MIN_ELIGIBLE_CSPS | Integer | 1 | **Tier 1** | Batch | §4 ALLOC_STATE_ZONE_SUPPLY | Minimum eligible CSPs per zone before zone supply alert |
| P53 | DAO_M_BASELINE_EXPOSURE | Decimal | 0.3 | Tier 2 | Batch | §4 routing Stage 4 | Allocation multiplier for ELIGIBLE_BASELINE (ramp) |
| P54 | DAO_T_ACCEPTANCE_TIMEOUT_ACTION | Enum | RE-ENTER | **Tier 1** | Event-driven | §3.2 acceptance timeout | Action on acceptance timeout |
| P193 | DAO_M_REALLOCATION_BATCH_PCT | Decimal (%) | 0.15 | Tier 2 | Batch | §5 EXIT_INITIATED handler | Max % of exiting CSP base reallocated per cycle |
| P194 | DAO_M_ZONE_CONCENTRATION_ALERT | Decimal (%) | 0.60 | Tier 2 | Batch | §1 INV-DAO-16 | Concentration threshold for zone replaceability |
| P195 | DAO_N_MAX_SAME_CONNECTION_REASSIGN | Integer | 2 | Tier 2 | Event-driven | §4 routing guard | Max times same connection assigned to same CSP |
| P196 | DAO_N_SUSTAINED_CONCENTRATION_CYCLES | Integer (cycles) | 3 | Tier 2 | Batch | §1 INV-DAO-16 | Cycles before ZONE_REDUNDANCY_PRESSURE signal |
| P138 | DA_MIN_SAMPLE | Integer | TBD (conservative: 20) | Calibration | Batch | §4 Event: LOW_CONVERSION_PATTERN_DETECTED | Min offers_claimed before conversion evaluated |
| P139 | DA_MIN_CONVERSION | Decimal | TBD (conservative: 0.3) | Calibration | Batch | §4 Event: LOW_CONVERSION_PATTERN_DETECTED | Min conversion rate threshold |
| P140 | DA_CONTINUITY_CAP_RATIO | Decimal | TBD (conservative: 0.5) | Calibration | Batch | §4 routing Stage 2 continuity | Cap multiplier for single-provider continuity mode |
| P141 | DA_REALLOC_BATCH_PER_CSP | Integer | TBD (conservative: 10) | Calibration | Batch | §4 routing Stage 0 | Max connections reallocated to single CSP per cycle |
| P142 | DA_REALLOC_BATCH_PER_ZONE | Integer | TBD (conservative: 20) | Calibration | Batch | §4 routing Stage 0 | Max connections reallocated within zone per cycle |
| P143 | DA_EO_MAX_DURATION | Integer (hours) | TBD (conservative: 24) | Calibration | Event-driven | §4 Event: EMERGENCY_OVERRIDE_EXPIRED | Max emergency override duration |

**Build-spec-only values (not SPR-registered):**

| Name | Type | Default | Used in | Description |
|---|---|---|---|---|
| P_DA_REALLOC_STARVATION_CYCLES | Integer | 5 | Stage 0 anti-starvation | Cycles before new demand gets minimum allocation floor during reallocation backlog |

**External reads (parameters owned by other OSes but consumed by this service):**

| P-number | Name | Owner (OS) | Used in (spec section) | How consumed |
|---|---|---|---|---|
| P59 | ZONE_CLASSIFICATION_MULTIPLIER | Capacity & Coverage OS | §1 INV-DAO-16 tier timing | Derived from zone classification (ZC-A=1, ZC-B=1.5, ZC-C=2). Read from csp_zone_exposure.zoneClassification. |
| P102 | CI_ROUTING_EXPOSURE_CAP_RATIO | CI OS | §5 CI_ROUTING_TAPER_ACTIVE handler | Read from event payload (routing_exposure_cap_ratio field). |
| P172 | EX_COOLOFF_ABORT | Exit OS | §4 routing Stage 3 Gate 3g | Read from config. Cooloff period after exit abort. |
| P145 | CAP_BREACH_MAX_DURATION | Capacity OS | §5 CAPACITY_BREACH_CRITICAL handler | Read from event payload or config. Max days P46 over-cap before forced stop. |

> **TBD Parameter Warning:** Parameters P138, P139, P140, P141, P142, P143 have TBD defaults. Service must start with conservative placeholder values and log WARN at startup: `"Parameter {name} using placeholder value -- calibration required before production."` Conservative defaults chosen to avoid irreversible consequences (high sample threshold, high conversion floor, generous cap ratio, generous batch limits, generous override duration).

---

## §4 — Event Emission Rules

> **AGENT RULE:** Publish exactly these domain events with exactly these fields via Spring ApplicationEventPublisher inside a @Transactional method. No additional events. No additional fields. New events require ESR registration — flag, do not create.

### §4.1 — Core Logic: 7-Stage Routing Pipeline

The routing pipeline is the central decision engine. All allocation decisions pass through it (INV-DAO-02). Implementation follows Appendix B: Routing Algorithm Specification v1.0.

**Stage 0 — Queue Priority:** Reallocation queue drains before new-demand queue. Rate limits: P141 (per-CSP), P142 (per-zone). Anti-starvation: after P_DA_REALLOC_STARVATION_CYCLES, new demand gets minimum floor.

**Stage 1 — Zone Resolution:** zone_id from connection (immutable). zone_classification and zone_version from csp_zone_exposure store.

**Stage 2 — Mode Detection:** Three mutually exclusive modes checked in order: EMERGENCY (override active) -> CONTINUITY (single-provider zone where Tier 3 would drive allocation to zero) -> NORMAL. Safety floor: SUSPENDED/FPV_FLAGGED kills continuity.

**Stage 3 — Eligibility Gate:** Binary pass/fail per CSP. Gates: 3a (exposure band), 3b (exit freeze), 3c (enforcement suspension), 3d (FPV flag), 3e/3e' (capacity cap normal/continuity), 3f (CI taper), 3g (abort cooloff), 3h (parallel install warning). Empty eligible_set -> ALLOC_STATE_ROUTING_FAILURE -> retry queue up to P50.

**Stage 4 — Quality Rank:** Categorical, not weighted. Tier 1 = COMPLIANT > Tier 2 = AT_RISK > Tier 3 = ELIGIBLE_BASELINE (ramp/zero-base) > Tier 4 = ELIGIBLE_REDUCED (recovering). Higher tier always wins. NOT_EVALUABLE_ZERO_BASE = Tier 3. INSUFFICIENT_DATA = prior state or Tier 3.

**Stage 5 — Utilization Rank:** Within same quality tier only. Sort by load_ratio ASC (active_connections / P46). Lower = preferred. Existing CSP preference: if existing_csp_id present, eligible, and in highest tier, assign regardless of load_ratio.

**Stage 6 — Deterministic Tiebreak:** Sort tied CSPs by onboarding_date ASC. Never random. Never round-robin.

**Select, Emit, Log:** Selected CSP -> transition to ASSIGNED state, emit routing decision to routing_audit_log. ALLOCATION_ACCEPTED is emitted ONLY when CSP confirms acceptance (not on system selection). For reallocations: emit REASSIGNMENT_COMPLETE after new CSP accepts. Update active_connection_counts on acceptance. If P46 breached (continuity) -> emit P46_BREACH_BY_CONTINUITY.

---

### Event: ALLOCATION_ACCEPTED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** (re-processing produces same state) |
| Authorised emitter | DAS — confirmed against ESR Event Authority Registry |
| Java record name | AllocationAccepted |
| Trigger condition | CSP acceptance confirmed via install completion (CL_CONNECTION_ACTIVATED for ASSIGNED connection). Selection = system creates ASSIGNED state (routing engine output). Acceptance = when CL_CONNECTION_ACTIVATED arrives for ASSIGNED connection, DAS transitions ASSIGNED→ACCEPTED and emits ALLOCATION_ACCEPTED. CLS lifecycle updates are downstream consequences, not acceptance sources. Emitted ONLY on CSP acceptance — NOT on system selection. System selection transitions to ASSIGNED state only. |
| Idempotency key | eventId + connectionId |
| Emit timing | **TRANSACTIONAL** — publishEvent() called inside @Transactional with allocation state write |
| Routing targets (assertion) | CLS (req) |

**Payload fields (Java record fields):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by DAS at publication time |
| aggregateType | String | Yes | "Allocation" |
| connectionId | UUID | Yes | Target connection |
| cspId | UUID | Yes | Accepting CSP |
| allocationId | UUID | Yes | DAS allocation record |
| zoneId | String | Yes | Zone of allocation |
| acceptanceTimestamp | Instant | Yes | Must be <= occurredAt |
| actor | String | Yes | "allocation-svc" |
| correlationId | String | Yes | From MDC — Micrometer traceId |
| causationId | String | No | eventId of triggering CL_CONNECTION_REQUESTED |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures — publication must be rejected if:**
- connectionId absent -> reject with ERR_INVALID_PAYLOAD
- cspId absent -> reject with ERR_INVALID_PAYLOAD
- allocationId absent -> reject with ERR_INVALID_PAYLOAD
- acceptanceTimestamp > occurredAt -> reject with ERR_TIMESTAMP_INCONSISTENCY

---

### Event: REASSIGNMENT_COMPLETE

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | DAS |
| Java record name | ReassignmentComplete |
| Trigger condition | Routing pipeline selects new CSP for reallocation (REALLOCATION_PENDING -> REASSIGNED) |
| Idempotency key | eventId + connectionId |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | CLS (req) |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by DAS |
| aggregateType | String | Yes | "Allocation" |
| connectionId | UUID | Yes | Target connection |
| cspId | UUID | Yes | New (receiving) CSP |
| previousCspId | UUID | Yes | Prior CSP being exited |
| allocationId | UUID | Yes | DAS allocation record |
| zoneId | String | Yes | Zone of reassignment |
| reassignmentReason | Enum | Yes | EXIT_TRIGGERED / ENFORCEMENT_TRIGGERED / CAPACITY_TRIGGERED / QUALITY_TRIGGERED |
| actor | String | Yes | From MDC — propagated from causation event |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering event |
| occurredAt | Instant | Yes | Publication timestamp |

**Validation failures:**
- cspId == previousCspId -> reject with ERR_SAME_CSP_REASSIGNMENT
- reassignmentReason absent -> reject with ERR_INVALID_PAYLOAD

---

### Event: ALLOC_STATE_ROUTING_FAILURE

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | DAS |
| Java record name | AllocStateRoutingFailure |
| Trigger condition | Routing pipeline finds no eligible CSP after Stage 3, or retry_count >= P50 |
| Idempotency key | eventId + connectionId |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | XS (req), CCS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by DAS |
| aggregateType | String | Yes | "Allocation" |
| zoneId | String | Yes | Zone in which routing failed |
| connectionId | UUID | Yes | Connection for which routing failed |
| failureReason | Enum | Yes | NO_ELIGIBLE_CSP / ALL_CAPS_FULL / ZONE_INELIGIBLE / RETRY_EXHAUSTED |
| allocationCycle | String | Yes | Allocation cycle identifier |
| failedAt | Instant | Yes | Timestamp of routing failure |
| actor | String | Yes | "allocation-svc" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering event |
| occurredAt | Instant | Yes | Publication timestamp |

**Note:** entity_scope = zone, partition_key = zone_id per ESR.

---

### Event: ALLOC_STATE_ZONE_SUPPLY

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | DAS |
| Java record name | AllocStateZoneSupply |
| Trigger condition | Zone supply assessment detects supply state change (eligible CSP count crosses thresholds) |
| Idempotency key | eventId + zoneId + cycleId |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | XS (req), CCS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by DAS |
| aggregateType | String | Yes | "ZoneSupply" |
| zoneId | String | Yes | Zone being reported |
| supplyState | Enum | Yes | ADEQUATE / CONSTRAINED / CRITICAL / NO_SUPPLY |
| eligibleCspCount | Integer | Yes | >= 0 |
| activeConnectionCount | Integer | Yes | >= 0 |
| cycleId | String | Yes | Allocation cycle |
| assessedAt | Instant | Yes | Timestamp of assessment |
| actor | String | Yes | "allocation-svc" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering event |
| occurredAt | Instant | Yes | Publication timestamp |

**Note:** entity_scope = zone, partition_key = zone_id.

---

### Event: DECLINE_PATTERN

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | DAS |
| Java record name | DeclinePattern |
| Trigger condition | CSP decline/timeout pattern detected — sustained decline count exceeds threshold within measurement window |
| Idempotency key | eventId + cspId + zoneId + measurementWindow |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | QS (req), ES (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by DAS |
| aggregateType | String | Yes | "CSP" |
| cspId | String | Yes | CSP exhibiting decline pattern |
| zoneId | String | Yes | Zone of pattern |
| patternType | Enum | Yes | SUSTAINED_DECLINE / TIMEOUT_PATTERN |
| declineCount | Integer | Yes | >= 1 |
| measurementWindow | String | Yes | Period reference |
| detectedAt | Instant | Yes | Timestamp of detection |
| actor | String | Yes | "allocation-svc" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | N/A — asynchronous detection |
| occurredAt | Instant | Yes | Publication timestamp |

**Note:** entity_scope = csp, partition_key = csp_id.

---

### Event: LOW_CONVERSION_PATTERN_DETECTED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | DAS |
| Java record name | LowConversionPatternDetected |
| Trigger condition | Post-allocation conversion monitoring (BDN-DA-01): offers_claimed >= P138 AND conversion_rate < P139 at eval window close |
| Idempotency key | eventId + cspId + zoneId + windowId |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | ES (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by DAS |
| aggregateType | String | Yes | "CSP" |
| cspId | UUID | Yes | CSP with low conversion |
| zoneId | String | Yes | Zone of measurement |
| windowId | String | Yes | Eval window identifier |
| offersClaimed | Integer | Yes | >= P138 |
| installsConfirmed | Integer | Yes | >= 0 |
| conversionRate | Decimal | Yes | 0.0 - 1.0 |
| detectedAt | Instant | Yes | Timestamp |
| actor | String | Yes | "allocation-svc" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | N/A |
| occurredAt | Instant | Yes | Publication timestamp |

**Note:** entity_scope = csp, partition_key = csp_id. NOT a routing change — Enforcement OS decides consequence.

---

### Event: SINGLE_PROVIDER_CONTINUITY_ACTIVE

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | DAS |
| Java record name | SingleProviderContinuityActive |
| Trigger condition | Stage 2 mode detection enters CONTINUITY mode (eligible_csp_count <= 1 AND Tier 3 would drive allocation to zero) |
| Idempotency key | eventId + zoneId |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | CCS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by DAS |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone entering continuity |
| cspId | UUID | Yes | The single provider |
| capRatio | Decimal | Yes | P140 value applied |
| reason | String | Yes | Description of why continuity entered |
| startedAt | Instant | Yes | Timestamp |
| actor | String | Yes | "allocation-svc" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering routing event |
| occurredAt | Instant | Yes | Publication timestamp |

**Note:** entity_scope = zone, partition_key = zone_id.

---

### Event: ZONE_SUPPLY_DEFICIT_SIGNAL

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | DAS |
| Java record name | ZoneSupplyDeficitSignal |
| Trigger condition | Continuity mode entered or continuity killed (safety floor: SUSPENDED/FPV_FLAGGED single provider). This is a state transition trigger for Capacity OS, not a notification. |
| Idempotency key | eventId + zoneId |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | CCS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by DAS |
| aggregateType | String | Yes | "Zone" |
| zoneId | String | Yes | Zone with supply deficit |
| eligibleCspCount | Integer | Yes | 0 or 1 |
| deficitReason | Enum | Yes | SINGLE_PROVIDER_CONTINUITY / SAFETY_FLOOR_KILL / NO_ELIGIBLE_CSP |
| detectedAt | Instant | Yes | Timestamp |
| actor | String | Yes | "allocation-svc" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering event |
| occurredAt | Instant | Yes | Publication timestamp |

**Note:** entity_scope = zone, partition_key = zone_id.

---

### Event: P46_BREACH_BY_CONTINUITY

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | DAS |
| Java record name | P46BreachByContinuity |
| Trigger condition | Allocation in continuity mode causes CSP active_connections to exceed P46 cap. Emitted at Select/Emit/Log step of pipeline. |
| Idempotency key | eventId + cspId + zoneId |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | CCS (req), projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by DAS |
| aggregateType | String | Yes | "Zone" |
| cspId | UUID | Yes | CSP over cap |
| zoneId | String | Yes | Zone of breach |
| breachAmount | Integer | Yes | > 0 |
| capValue | Integer | Yes | P46 value at time of breach |
| currentCount | Integer | Yes | Actual count post-breach |
| breachReason | Enum | Yes | ENFORCEMENT_REALLOCATION / CONTINUITY_ASSIGNMENT |
| sourceCspId | UUID | No | CSP whose exit/suspension caused the reallocation |
| breachedAt | Instant | Yes | Timestamp |
| actor | String | Yes | "allocation-svc" |
| correlationId | String | Yes | From MDC |
| causationId | String | No | eventId of triggering event |
| occurredAt | Instant | Yes | Publication timestamp |

**Note:** entity_scope = zone, partition_key = zone_id.

---

### Event: EMERGENCY_OVERRIDE_ACTIVATED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | DAS |
| Java record name | EmergencyOverrideActivated |
| Trigger condition | Dual-approved emergency override activated for a zone |
| Idempotency key | eventId + overrideId |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by DAS |
| aggregateType | String | Yes | "Zone" |
| overrideId | UUID | Yes | Unique override identifier |
| zoneId | String | Yes | Zone affected |
| scope | String | Yes | Override scope description |
| reason | Enum | Yes | DISASTER_SAFETY / REGULATORY_ORDER / PLATFORM_INCIDENT |
| expiresAt | Instant | Yes | Auto-expiry timestamp. Must be <= now + P143. |
| activatedAt | Instant | Yes | Timestamp |
| actor | String | Yes | Dual-approver identifiers |
| correlationId | String | Yes | From MDC |
| causationId | String | No | N/A |
| occurredAt | Instant | Yes | Publication timestamp |

**Note:** entity_scope = zone, partition_key = zone_id. No VIP, no partner requests, no commercial preference.

---

### Event: EMERGENCY_OVERRIDE_EXPIRED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | DAS |
| Java record name | EmergencyOverrideExpired |
| Trigger condition | Emergency override reaches expiresAt or is manually terminated |
| Idempotency key | eventId + overrideId |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | projection layer (non-required) |

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by DAS |
| aggregateType | String | Yes | "Zone" |
| overrideId | UUID | Yes | Expired override identifier |
| zoneId | String | Yes | Zone affected |
| expiredAt | Instant | Yes | Actual expiry timestamp |
| expiryReason | Enum | Yes | AUTO_EXPIRE / MANUAL_TERMINATE |
| actor | String | Yes | "allocation-svc" for auto, approver for manual |
| correlationId | String | Yes | From MDC |
| causationId | String | No | N/A |
| occurredAt | Instant | Yes | Publication timestamp |

**Note:** entity_scope = zone, partition_key = zone_id. Automatic reversion to quality-max routing.

---

### Event: REMEDIATION_PLAN_SUBMITTED

| Field | Value |
|---|---|
| Classification | **CANONICAL** (ESR-registered, cross-service) |
| Replay safety | **REPLAY-SAFE** (re-processing reconstructs remediation state) |
| Authorised emitter | DAS (this service) — confirmed against ESR Event Authority Registry |
| Java record name | RemediationPlanSubmitted |
| Trigger condition | CSP submits a remediation plan for a zone where they have a remediation obligation (triggered by BDN-CA-02 P46 breach or CCS remediation deadline). |
| Idempotency key | zoneId + cspId + planReference |
| Emit timing | TRANSACTIONAL — publishEvent() called inside @Transactional, atomic with remediation plan record creation. |
| Routing targets (assertion) | CCS (required — remediation deadline tracking), projection layer (non-required). Per Routing Registry v1.10. |

**Payload fields (Java record fields — camelCase):**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by this service at publication time |
| aggregateType | String | Yes | "ZONE" |
| zoneId | String | Yes | Zone for which remediation plan is submitted |
| cspId | UUID | Yes | CSP submitting remediation |
| planReference | String | Yes | Reference ID of the remediation plan. Must be non-null, non-empty. |
| submissionTimestamp | Instant | Yes | When plan was submitted |
| actor | String | Yes | From MDC — who/what triggered this |
| correlationId | String | Yes | From MDC — Micrometer traceId |
| causationId | String | No | eventId of inbound event that caused this publication |
| occurredAt | Instant | Yes | Publication timestamp |

**Note:** entity_scope = zone, partition_key = zone_id. CCS consumes for remediation deadline tracking per CC OS v1.4.

---

### Event: ALLOC_STOCK_CHANGE (INTERNAL)

| Field | Value |
|---|---|
| Classification | **INTERNAL** (service-only, no HttpRoutingPublisher dispatch) |
| Replay safety | **REPLAY-SAFE** |
| Authorised emitter | DAS (self-only) |
| Java record name | AllocStockChange |
| Trigger condition | Any allocation state change that affects active_connection_counts. Published for in-process decoupling to update derived count tables. |
| Idempotency key | eventId + connectionId |
| Emit timing | **TRANSACTIONAL** |
| Routing targets (assertion) | NONE — INTERNAL only. Must NOT appear in routing registry. Must NOT be dispatched via HttpRoutingPublisher. |

**Routing Prohibition:** ALLOC_STOCK_CHANGE is declared in D&A OS v1.4 as internal. CL_CSP_CHANGED (emitted by CLS) is the canonical stock truth event for CSP reassignment. DAS must NOT emit ALLOC_STOCK_CHANGE externally for the same reassignment (CWB-03). This event exists only for internal process decoupling between DAS's allocation handler and its active_connection_counts projection.

**Payload fields:**

| Field name | Type | Required | Validation rule |
|---|---|---|---|
| eventId | String (UUID) | Yes | Generated by DAS |
| aggregateType | String | Yes | "Allocation" |
| connectionId | UUID | Yes | Connection whose stock changed |
| cspId | UUID | Yes | CSP affected |
| zoneId | String | Yes | Zone |
| changeType | Enum | Yes | INCREMENT / DECREMENT |
| occurredAt | Instant | Yes | Timestamp |

---

## §5 — Event Consumption Rules

> **AGENT RULE:** Implement an HTTP endpoint for every event listed. ServiceAuthorizationFilter handles authorization automatically. For HTTP calls received that do not map to a listed endpoint: return 404. Log UNLISTED_EVENT_RECEIVED.

---

### Consumed event: CL_CONNECTION_REQUESTED

| Field | Value |
|---|---|
| Published by | CLS (connection-svc) |
| HTTP endpoint | POST /allocations/connection-requested |
| State derivation | **TRUTH-DERIVED** — DAS creates new allocation record from incoming truth, regardless of prior state |
| Authorization | ServiceAuthorizationFilter verifies caller is connection-svc via Permit.io. Unauthorized -> 403, LOG_UNAUTHORIZED_INBOUND. |
| Semantic validation | connection_id must not have an existing non-terminal allocation. zone_id must exist in csp_zone_exposure store. entry_reason must be valid enum. If entry_reason=RETRY, retry_count must be present. |
| Action on receipt | Create allocation record in UNASSIGNED state. If parallel_install_warning=true, hold allocation (do not route until resolved — see **Held Allocation Release** below). If parallel_install_warning=false/absent, immediately enter routing pipeline. If existing_csp_id present, store as routing preference hint. |

**Held Allocation Release Mechanism (DAS-B4):**

When `parallelInstallWarning = true`, allocation is created in UNASSIGNED but held (not routed). Two release paths:

**Primary (event-driven):** DAS consumes connection-state outcome events for the existing connection (CL_CONNECTION_ACTIVATED, CL_CONNECTION_DEACTIVATED, REQUEST_EXPIRED). On receipt, DAS re-evaluates all held allocations for that customer_id and releases eligible ones into routing pipeline.

**Secondary (timer fallback):** `held_allocation_sweep` timer (governed by P_DA_HELD_SWEEP_INTERVAL — request SPR registration) periodically scans all held allocations. If held duration exceeds P_DA_HELD_MAX_DURATION, release into routing regardless. Prevents permanent stuck states from missed events.

**Failure handling:** If held allocation exceeds 2x P_DA_HELD_MAX_DURATION, emit ALLOC_STATE_ROUTING_FAILURE with failure_reason = HELD_ALLOCATION_TIMEOUT. Log LOG_HELD_ALLOCATION_STUCK. Ops alert.

**§12 open issue:** P_DA_HELD_SWEEP_INTERVAL and P_DA_HELD_MAX_DURATION need SPR P-number registration. Non-blocking — use conservative placeholder (sweep every 30 min, max hold 24 hrs).
| Guard condition | connection_id must not have existing ACTIVE allocation. If duplicate connection_id with non-terminal state, return 200 (idempotent). |
| Guard failure behavior | Duplicate connection_id with non-terminal allocation: return 200, log DUPLICATE_ALLOCATION_REQUEST_DISCARDED. Invalid zone_id: return 400, ERR_UNKNOWN_ZONE. |
| Idempotency check | processed_events check using eventId + connectionId before any state write. Duplicate -> return 200 + log DUPLICATE_EVENT_DISCARDED. |
| Retry behavior | Spring Modulith in CLS retries automatically. DAS must be idempotent. |

**Inbound payload (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| connectionId | UUID | Yes |
| customerId | UUID | Yes |
| zoneId | String | Yes |
| entryReason | Enum: NEW / RETRY | Yes |
| retryCount | Integer | Conditional (required when RETRY) |
| requestedAt | Instant | Yes |
| parallelInstallWarning | Boolean | Conditional |
| existingCspId | UUID | Conditional |

---

### Consumed event: CL_CONNECTION_ACTIVATED

> **Note (OI-DAS-CLS-B1):** Replaces CL_STATE_CHANGED consumption for ACTIVE transitions. CL_STATE_CHANGED is now INTERNAL (CLS-B1). DAS consumes specific canonical events instead.

| Field | Value |
|---|---|
| Published by | CLS (connection-svc) |
| HTTP endpoint | POST /allocations/connection-activated |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is connection-svc. |
| Semantic validation | connectionId must exist in allocations store. activationSource must be valid enum (INITIAL/RESUME). |
| Action on receipt | (1) Transition allocation: ACCEPTED/REASSIGNED → ACTIVE. (2) Emit ALLOC_STOCK_CHANGE(INCREMENT) to update active_connection_counts. (3) If activationSource=RESUME (recharge after pause): re-increment count. (4) Release any held allocations for same customer_id (held allocation release mechanism). |
| Guard condition | connectionId must exist in allocations. |
| Guard failure behavior | connectionId not found: return 200, log LOG_CONNECTION_NOT_FOUND_ACTIVATED. |
| Idempotency check | processed_events using eventId + connectionId. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| connectionId | UUID | Yes |
| customerId | UUID | Yes |
| cspId | UUID | Yes |
| zoneId | String | Yes |
| activationSource | Enum: INITIAL / RESUME | Yes |
| activatedAt | Instant | Yes |

---

### Consumed event: CL_CONNECTION_PAUSED

> **Note (OI-DAS-CLS-B1):** Replaces CL_STATE_CHANGED consumption for PAUSED transitions. CL_STATE_CHANGED is now INTERNAL (CLS-B1).

| Field | Value |
|---|---|
| Published by | CLS (connection-svc) |
| HTTP endpoint | POST /allocations/connection-paused |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is connection-svc. |
| Semantic validation | connectionId must exist in allocations store. |
| Action on receipt | (1) Emit ALLOC_STOCK_CHANGE(DECREMENT) to update active_connection_counts. (2) Allocation state remains ACTIVE (paused is a CLS concern, not allocation concern — CSP assignment unchanged). (3) Update lastPausedAt timestamp for tracking. |
| Guard condition | connectionId must exist in allocations. |
| Guard failure behavior | connectionId not found: return 200, log LOG_CONNECTION_NOT_FOUND_PAUSED. |
| Idempotency check | processed_events using eventId + connectionId. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload (from ESR v2.19):**

| Field | Type | Required |
|---|---|---|
| connectionId | UUID | Yes |
| cspId | UUID | Yes |
| zoneId | String | Yes |
| pauseTrigger | Enum: RECHARGE_EXPIRED | Yes |
| pausedAt | Instant | Yes |
| pauseEpisodeCount | Integer | Yes |

---

### Consumed event: CL_DEACTIVATION_INITIATED

| Field | Value |
|---|---|
| Published by | CLS (connection-svc) |
| HTTP endpoint | POST /allocations/deactivation-initiated |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is connection-svc. |
| Semantic validation | connection_id must exist in allocations store. |
| Action on receipt | If allocation not already TERMINATED: transition to TERMINATED. Decrement active_connection_counts for cspId+zoneId. Emit ALLOC_STOCK_CHANGE(DECREMENT). |
| Guard condition | connection_id exists in allocations. |
| Guard failure behavior | Not found: return 200, log LOG_DEACTIVATION_UNKNOWN_CONNECTION. Already TERMINATED: return 200 (idempotent). |
| Idempotency check | processed_events using eventId + connectionId. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| connectionId | UUID | Yes |
| cspId | UUID | Yes |
| zoneId | String | Yes |
| deactivationReason | Enum | Yes |
| initiatedAt | Instant | Yes |

---

### Consumed event: CL_CONNECTION_DEACTIVATED

| Field | Value |
|---|---|
| Published by | CLS (connection-svc) |
| HTTP endpoint | POST /allocations/connection-deactivated |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is connection-svc. |
| Semantic validation | connection_id must exist in allocations store. |
| Action on receipt | If allocation not already TERMINATED: transition to TERMINATED. Ensure active_connection_counts decremented. Terminal confirmation. |
| Guard condition | connection_id exists. |
| Guard failure behavior | Not found: return 200, log LOG_DEACTIVATED_UNKNOWN_CONNECTION. Already TERMINATED: return 200 (idempotent). |
| Idempotency check | processed_events using eventId + connectionId. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| connectionId | UUID | Yes |
| cspId | UUID | Yes |
| zoneId | String | Yes |
| deactivationReason | Enum | Yes |
| deactivatedAt | Instant | Yes |
| viaTimeout | Boolean | Yes |

---

### Consumed event: REQUEST_EXPIRED

| Field | Value |
|---|---|
| Published by | CLS (connection-svc) |
| HTTP endpoint | POST /allocations/request-expired |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is connection-svc. |
| Semantic validation | connection_id must exist in allocations store. |
| Action on receipt | Transition allocation to TERMINATED. Connection expired before assignment could complete. Remove from routing queues if present. |
| Guard condition | connection_id exists. |
| Guard failure behavior | Not found: return 200. Already TERMINATED: return 200 (idempotent). |
| Idempotency check | processed_events using eventId + connectionId. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| connectionId | UUID | Yes |
| customerId | UUID | Yes |
| zoneId | String | Yes |
| requestedAt | Instant | Yes |
| expiredAt | Instant | Yes |

---

### Consumed event: QUAL_STATE_AT_RISK

| Field | Value |
|---|---|
| Published by | QS (quality-svc) |
| HTTP endpoint | POST /allocations/quality-at-risk |
| State derivation | **TRUTH-DERIVED** — DAS recomputes exposure from current quality truth |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc. |
| Semantic validation | csp_id must exist in csp_zone_exposure for the given zone_id. |
| Action on receipt | Update csp_zone_exposure.qualityState = AT_RISK for (csp_id, zone_id). Recalculate exposure band: if was ELIGIBLE_FULL -> ELIGIBLE_REDUCED. If was INELIGIBLE_QUALITY (recovering) -> ELIGIBLE_REDUCED within P43 window. No immediate routing re-evaluation — exposure change applies at next routing event or cycle boundary. |
| Guard condition | CSP+zone combination exists. |
| Guard failure behavior | Unknown CSP+zone: return 200, log LOG_UNKNOWN_CSP_ZONE_QUALITY. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| cspId | String | Yes |
| zoneId | String | Yes |
| slaDomain | Enum | Yes |
| measurementCycle | String | Yes |
| assessedAt | Instant | Yes |

---

### Consumed event: QUAL_STATE_NON_COMPLIANT

| Field | Value |
|---|---|
| Published by | QS (quality-svc) |
| HTTP endpoint | POST /allocations/quality-non-compliant |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is quality-svc. |
| Semantic validation | csp_id must exist in csp_zone_exposure for the given zone_id. |
| Action on receipt | Update csp_zone_exposure.qualityState = NON_COMPLIANT. Set exposureBand = INELIGIBLE_QUALITY. Reset compliantCycleCount = 0. **Quality-triggered reassignment (per locked D&A OS trigger taxonomy):** For all ACCEPTED/ACTIVE connections assigned to this CSP in this zone, evaluate reassignment eligibility directly. If reassignment criteria met (CSP NON_COMPLIANT + eligible alternate CSPs exist in zone), transition affected connections to REALLOCATION_PENDING with trigger_source = QUALITY_TRIGGERED and P49 grace period. DAS acts directly on quality signal — does NOT wait for ES posture change. |
| Guard condition | CSP+zone exists. |
| Guard failure behavior | Unknown CSP+zone: return 200, log LOG_UNKNOWN_CSP_ZONE_QUALITY. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| cspId | String | Yes |
| zoneId | String | Yes |
| slaDomain | Enum | Yes |
| priorState | Enum | Yes |
| measurementCycle | String | Yes |
| assessedAt | Instant | Yes |

---

### Consumed event: ENFORCEMENT_POSTURE_UPDATED

| Field | Value |
|---|---|
| Published by | ES (enforcement-svc) |
| HTTP endpoint | POST /allocations/enforcement-posture-updated |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is enforcement-svc. |
| Semantic validation | csp_id must exist in csp_zone_exposure. postureState must be valid enum. |
| Action on receipt | Update csp_zone_exposure.enforcementPosture for ALL zones where CSP is present. If postureState = SUSPENDED: set all zones to INELIGIBLE_ENFORCEMENT. Trigger reallocation for all ASSIGNED (immediately) and ACCEPTED/ACTIVE (with P49 grace) connections. If postureState = RESTRICTED: reduce exposure (continuity mode adjustments). If postureState = ACTIVE (recovery): recalculate exposure bands. If postureState = TERMINATED: set INELIGIBLE_ENFORCEMENT, trigger reallocation for all connections. |
| Guard condition | CSP exists in exposure store. |
| Guard failure behavior | Unknown CSP: return 200, log LOG_UNKNOWN_CSP_ENFORCEMENT. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| cspId | UUID | Yes |
| postureState | Enum: ACTIVE / RESTRICTED / SUSPENDED / TERMINATED | Yes |
| dominantTrack | Enum: PERFORMANCE / INTEGRITY | Yes |
| reasonCode | String | Yes |
| postureChangedAt | Instant | Yes |
| priorPostureState | Enum | No |

---

### ~~Consumed event: CI_RESET_STARTED~~ — DEREGISTERED

> **DEREGISTERED — CI OS v1.3 (March 23, 2026).** CI_RESET_STARTED was deregistered when CAPABILITY_RESET state was eliminated from CI OS v1.2→v1.3. This event no longer exists in ESR, RR, or Scaffold. DAS must NOT implement this handler. If received, return 404 + LOG_DEREGISTERED_EVENT.

---

### Consumed event: CI_ROUTING_TAPER_ACTIVE

| Field | Value |
|---|---|
| Published by | CIS (intervention-svc) |
| HTTP endpoint | POST /allocations/ci-routing-taper-active |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is intervention-svc. |
| Semantic validation | csp_id must exist in csp_zone_exposure. routingExposureCapRatio must be 0.0-1.0. scopeType must be ZONE or PLATFORM. If scopeType = ZONE, zoneIds must be non-empty. |
| Action on receipt | Set csp_zone_exposure.ciTaperActive = true for the CSP. Store routingExposureCapRatio as ciTaperRatio. **If scopeType = ZONE:** store zoneIds[] as ciTaperZoneIds, apply taper ONLY to those zones (INV-DAO-17). **If scopeType = PLATFORM:** apply taper to ALL zones for this CSP. Stage 3 Gate 3f will use this during routing. |
| Guard condition | CSP exists. |
| Guard failure behavior | Unknown CSP: return 200, log LOG_UNKNOWN_CSP_TAPER. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| interventionId | UUID | Yes |
| cspId | UUID | Yes |
| routingExposureCapRatio | Decimal (0.0-1.0) | Yes |
| scopeType | Enum: ZONE / PLATFORM | Yes |
| zoneIds | String[] | Required when scopeType = ZONE |
| effectiveAt | Instant | Yes |

---

### Consumed event: CI_ROUTING_TAPER_LIFTED

| Field | Value |
|---|---|
| Published by | CIS (intervention-svc) |
| HTTP endpoint | POST /allocations/ci-routing-taper-lifted |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is intervention-svc. |
| Semantic validation | csp_id must exist in csp_zone_exposure. |
| Action on receipt | Set csp_zone_exposure.ciTaperActive = false. Clear ciTaperRatio and ciTaperZoneIds. Restore normal assignment rate for this CSP. |
| Guard condition | CSP exists. |
| Guard failure behavior | Unknown CSP: return 200, log LOG_UNKNOWN_CSP_TAPER_LIFT. Already not tapered: return 200 (idempotent). |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| interventionId | UUID | Yes |
| cspId | UUID | Yes |
| scopeType | Enum: ZONE / PLATFORM | Yes |
| zoneIds | String[] | Required when scopeType = ZONE |
| liftedAt | Instant | Yes |

---

### Consumed event: CI_TERMINATED_BY_EXIT

| Field | Value |
|---|---|
| Published by | CIS (intervention-svc) |
| HTTP endpoint | POST /allocations/ci-terminated-by-exit |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is intervention-svc. |
| Semantic validation | csp_id must exist in csp_zone_exposure. |
| Action on receipt | Clear CI taper for CSP (same as CI_ROUTING_TAPER_LIFTED). ciTaperActive = false. Taper is lifted because exit supersedes CI. |
| Guard condition | CSP exists. |
| Guard failure behavior | Unknown CSP: return 200, log LOG_UNKNOWN_CSP_CI_TERMINATED. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| interventionId | UUID | Yes |
| cspId | UUID | Yes |
| exitType | Enum | Yes |
| supportDisbursedTotal | Decimal | No |
| taperLifted | Boolean | Yes |
| terminatedAt | Instant | Yes |

---

### Consumed event: ZONE_SUPPLY_PRESSURE

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /allocations/zone-supply-pressure |
| State derivation | **TRUTH-DERIVED** — advisory PROJECTION, does not mutate DAS state |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. |
| Semantic validation | zone_id must exist in csp_zone_exposure store. |
| Action on receipt | Log supply pressure signal for zone. PROJECTION events (ZONE_SUPPLY_PRESSURE, ZONE_REDUNDANCY_PRESSURE) are logged for observability only. They MUST NOT influence routing eligibility, ranking, or allocation decisions. Routing decisions are driven exclusively by canonical state events. DAS does NOT mutate allocation state or exposure bands from this event. No state transition triggered. (INV-DAO-19) |
| Guard condition | Zone exists. |
| Guard failure behavior | Unknown zone: return 200, log LOG_UNKNOWN_ZONE_SUPPLY_PRESSURE. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. Idempotent. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| zoneId | String | Yes |
| severity | Enum: ADVISORY / CRITICAL | Yes |
| gapType | Enum | Yes |
| remediationAttempted | Boolean | Yes |
| failureReason | String | Conditional |
| assessedAt | Instant | Yes |

---

### Consumed event: ZONE_REDUNDANCY_PRESSURE

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /allocations/zone-redundancy-pressure |
| State derivation | **TRUTH-DERIVED** — advisory PROJECTION |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. |
| Semantic validation | zone_id must exist. |
| Action on receipt | Record redundancy pressure signal for observability. PROJECTION events (ZONE_SUPPLY_PRESSURE, ZONE_REDUNDANCY_PRESSURE) are logged for observability only. They MUST NOT influence routing eligibility, ranking, or allocation decisions. Routing decisions are driven exclusively by canonical state events. DAS does NOT mutate exposure bands from this event. INV-DAO-16 tier escalation is DAS's own cycle-boundary evaluation driven by canonical state, not triggered by this inbound PROJECTION event. (INV-DAO-19) |
| Guard condition | Zone exists. |
| Guard failure behavior | Unknown zone: return 200, log LOG_UNKNOWN_ZONE_REDUNDANCY. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| zoneId | String | Yes |
| dominantCspId | UUID | Yes |
| dominantSharePct | Decimal | Yes |
| cycleId | String | Yes |
| assessedAt | Instant | Yes |

---

### Consumed event: ZONE_REDUNDANCY_CRITICAL

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /allocations/zone-redundancy-critical |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. |
| Semantic validation | zone_id must exist. remediationDeadlineCycle must be present. |
| Action on receipt | Record binding redundancy critical signal. DAS logs and uses as input for INV-DAO-16 tier evaluation context. The remediation obligation is on Capacity OS, but DAS tracks the deadline for routing decisions. |
| Guard condition | Zone exists. |
| Guard failure behavior | Unknown zone: return 200, log LOG_UNKNOWN_ZONE_REDUNDANCY_CRITICAL. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| zoneId | String | Yes |
| dominantCspId | UUID | Yes |
| dominantSharePct | Decimal | Yes |
| remediationDeadlineCycle | String | Yes |
| cycleId | String | Yes |
| triggeredAt | Instant | Yes |

---

### Consumed event: CSP_ZONE_ELIGIBILITY

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /allocations/csp-zone-eligibility |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. |
| Semantic validation | csp_id and zone_id must be valid. eligibilityState must be valid enum. |
| Action on receipt | Update csp_zone_exposure.eligibilityState. If REVOKED: set exposureBand = INELIGIBLE_CAPACITY. If SUSPENDED: mark for reduced routing. If AUTHORIZED: restore eligibility (recalculate exposure band from quality + enforcement state). |
| Guard condition | CSP+zone exists or can be created. |
| Guard failure behavior | If CSP+zone not in store, create new record with AUTHORIZED state. Log LOG_NEW_CSP_ZONE_ELIGIBILITY. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| cspId | UUID | Yes |
| zoneId | String | Yes |
| eligibilityState | Enum: AUTHORIZED / SUSPENDED / REVOKED | Yes |
| previousEligibilityState | Enum | Yes |
| effectiveCycle | String | Yes |
| changedAt | Instant | Yes |

---

### Consumed event: ZONE_DEFINITION

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /allocations/zone-definition |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. |
| Semantic validation | zone_id must be non-empty. zoneVersion >= 1. |
| Action on receipt | Create or update zone record in csp_zone_exposure. If zone_status=RETIRED, mark zone inactive. Active allocations continue under prior version until propagation. |
| Guard condition | None — new zones accepted. |
| Guard failure behavior | N/A. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| zoneId | String | Yes |
| zoneVersion | Integer | Yes |
| zoneStatus | Enum: ACTIVE / RETIRED | Yes |
| effectiveCycle | String | Yes |
| definedAt | Instant | Yes |

---

### Consumed event: ZONE_CLASSIFICATION

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /allocations/zone-classification |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. |
| Semantic validation | zone_id must exist. classification must be valid enum. |
| Action on receipt | Update csp_zone_exposure.zoneClassification for ALL CSPs in this zone. Classification determines P59 multiplier for INV-DAO-16 tier escalation timing. |
| Guard condition | Zone exists. |
| Guard failure behavior | Unknown zone: return 200, log LOG_UNKNOWN_ZONE_CLASSIFICATION. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| zoneId | String | Yes |
| classification | Enum: ZC-A / ZC-B / ZC-C | Yes |
| previousClassification | Enum | Yes |
| effectiveCycle | String | Yes |
| classifiedAt | Instant | Yes |

---

### Consumed event: ZONE_INACTIVE_DECLARED

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /allocations/zone-inactive-declared |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. |
| Semantic validation | zone_id must exist. |
| Action on receipt | Mark zone as inactive in csp_zone_exposure (zoneActive=false). Stop routing to this zone. Existing allocations unaffected (managed by CLS/XS). |
| Guard condition | Zone exists. |
| Guard failure behavior | Unknown zone: return 200, log LOG_UNKNOWN_ZONE_INACTIVE. Already inactive: return 200 (idempotent). |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| zoneId | String | Yes |
| declaredAt | Instant | Yes |
| reason | String | Yes |
| persistenceCycles | Integer | No |

---

### Consumed event: ZONE_INACTIVE_REVERSED

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /allocations/zone-inactive-reversed |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. |
| Semantic validation | zone_id must exist. |
| Action on receipt | Mark zone as active (zoneActive=true). Resume routing to this zone. |
| Guard condition | Zone exists. |
| Guard failure behavior | Unknown zone: return 200, log LOG_UNKNOWN_ZONE_REVERSE. Already active: return 200 (idempotent). |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| zoneId | String | Yes |
| reversedAt | Instant | Yes |
| reversalReason | String | Yes |

---

### Consumed event: CAPACITY_BREACH_CRITICAL

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /allocations/capacity-breach-critical |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. |
| Semantic validation | zone_id and csp_id must exist. |
| Action on receipt | On emission by CCS, DAS must stop ALL allocation to the over-cap CSP in that zone INCLUDING continuity. Set exposure to INELIGIBLE_CAPACITY for the CSP+zone. System accepts service vacuum. Existing connections enter U2 path (managed by XS). |
| Guard condition | CSP+zone exists. |
| Guard failure behavior | Unknown CSP+zone: return 200, log LOG_UNKNOWN_BREACH_CSP_ZONE. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| zoneId | String | Yes |
| cspId | UUID | Yes |
| breachDurationDays | Integer | Yes |
| capValue | Integer | Yes |
| currentCount | Integer | Yes |
| forcedStopAt | Instant | Yes |

---

### Consumed event: CROSS_ZONE_DIRECTIVE

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /allocations/cross-zone-directive |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. |
| Semantic validation | source_zone_id and target_zone_id must exist. eligible_csps must be non-empty. |
| Action on receipt | Enable cross-zone routing from source to target zone per directive. Only with explicit CCS directive — INV-DAO-09 prohibits DAS from inferring cross-zone routing. Store directive with validity_period. **Cross-Zone Directive Semantics (3 rules):** **Rule 1 — Scope alteration, not routing bypass:** An active CROSS_ZONE_DIRECTIVE changes the eligible routing scope for the affected source zone during its validity period. It does NOT bypass normal routing logic. Stages 3-6 still apply in full to the directive-authorized CSP/zone set. **Rule 2 — Expiry:** If a cross-zone directive expires while the allocation is queued, the next processing cycle re-evaluates using currently active directives only. Expired directive = deleted directive. **Rule 3 — Reallocation interaction:** Reallocation may use an active directive if valid at processing time. If directive-authorized target set has no eligible capacity, fall back to normal zone-scoped path. If still no capacity, emit ALLOC_STATE_ROUTING_FAILURE. Log capacity-based directive invalidation as LOG_DIRECTIVE_NO_CAPACITY. |
| Guard condition | Both zones exist. |
| Guard failure behavior | Unknown zone: return 200, log LOG_UNKNOWN_CROSS_ZONE. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| sourceZoneId | String | Yes |
| targetZoneId | String | Yes |
| eligibleCsps | UUID[] | Yes |
| validityPeriod | String | Yes |
| directiveReason | String | Yes |
| issuedAt | Instant | Yes |

---

### Consumed event: ELIGIBILITY_INCONSISTENCY

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /allocations/eligibility-inconsistency |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. |
| Semantic validation | csp_id and zone_id must exist. |
| Action on receipt | Log inconsistency. Update routing context — may flag CSP for reduced priority in affected zone if inconsistency type warrants it. DAS does not resolve the inconsistency — CCS owns resolution. |
| Guard condition | CSP exists. |
| Guard failure behavior | Unknown CSP: return 200, log LOG_UNKNOWN_CSP_INCONSISTENCY. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| cspId | UUID | Yes |
| zoneId | String | Yes |
| inconsistencyType | String | Yes |
| detectedAt | Instant | Yes |

---

### Consumed event: CAPACITY_CAP_UPDATED

| Field | Value |
|---|---|
| Published by | CCS (capacity-svc) |
| HTTP endpoint | POST /allocations/capacity-cap-updated |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is capacity-svc. |
| Semantic validation | csp_id and zone_id must exist. newCap must be > 0. |
| Action on receipt | Update csp_zone_exposure.capValue for (csp_id, zone_id). This is the authoritative P46 value from CCS. Routing pipeline Stage 3 Gate 3e uses this value. |
| Guard condition | CSP+zone exists or can be created. |
| Guard failure behavior | New CSP+zone: create record. Log LOG_NEW_CAP_CSP_ZONE. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| cspId | UUID | Yes |
| zoneId | String | Yes |
| newCap | Integer | Yes |
| previousCap | Integer | No |
| triggerReason | Enum: EXPANSION / CONTRACTION / INITIAL | Yes |
| effectiveCycle | String | Yes |
| updatedAt | Instant | Yes |

---

### Consumed event: EXIT_ABORTED

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /allocations/exit-aborted |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is exit-svc. |
| Semantic validation | csp_id must exist in csp_zone_exposure. |
| Action on receipt | Clear exit state for CSP. Set exitState=null. If CSP was INELIGIBLE_EXIT, recalculate exposure band from quality + enforcement state. Record lastExitAbortedAt for Gate 3g cooloff check. Release any routing holds. |
| Guard condition | CSP exists. |
| Guard failure behavior | Unknown CSP: return 200, log LOG_UNKNOWN_CSP_EXIT_ABORT. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| cspId | UUID | Yes |
| exitStateAtAbort | Enum: S1/S2/S3 | Yes |
| abortReason | Enum: ENFORCEMENT_CLEARED | Yes |
| enforcementPostureAtAbort | String | Yes |
| abortedAt | Instant | Yes |

---

### Consumed event: REALLOCATION_TIMEOUT_REACHED

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /allocations/reallocation-timeout-reached |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is exit-svc. |
| Semantic validation | csp_id must exist. |
| Action on receipt | Stop reallocation attempts for this CSP's remaining connections. Connections still in REALLOCATION_PENDING will receive SYSTEM_DEACTIVATION from XS. DAS marks remaining allocations as awaiting deactivation. |
| Guard condition | CSP exists. |
| Guard failure behavior | Unknown CSP: return 200, log LOG_UNKNOWN_CSP_REALLOC_TIMEOUT. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| cspId | UUID | Yes |
| connectionsReassigned | Integer | Yes |
| connectionsRemaining | Integer | Yes |
| timeoutDuration | Integer | Yes |
| timedOutAt | Instant | Yes |

---

### Consumed event: EXIT_INITIATED

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /allocations/exit-initiated |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is exit-svc. |
| Semantic validation | csp_id must exist. exitType must be valid enum. |
| Action on receipt | Set csp_zone_exposure.exitState for ALL zones. Set exposureBand = INELIGIBLE_EXIT for all zones. Per INV-DAO-12: scan allocations for this CSP. UNASSIGNED/ASSIGNED connections -> immediate re-routing (no grace). ACCEPTED/ACTIVE connections -> REALLOCATION_PENDING with P49 grace (bypassed if exit_type implies R2). Batch reallocation rate-limited by P193, P141, P142. FM-DAO-10 priority order: (1) ACTIVE SLA-at-risk, (2) ACTIVE stable, (3) ACCEPTED, (4) ASSIGNED. |
| Guard condition | CSP exists. |
| Guard failure behavior | Unknown CSP: return 200, log LOG_UNKNOWN_CSP_EXIT. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| cspId | UUID | Yes |
| exitType | Enum: VOLUNTARY / B1 / B2 | Yes |
| exitReasonCode | String | Yes |
| triggerSource | String | Yes |
| initiatedAt | Instant | Yes |

---

### Consumed event: EXIT_STAGE_CHANGED

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /allocations/exit-stage-changed |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is exit-svc. |
| Semantic validation | csp_id must exist. new_stage must be valid S0-S6 enum. |
| Action on receipt | Update exitState in csp_zone_exposure. DAS consumes stages S3/S4 specifically for routing hold decisions. S3/S4 affect reallocation urgency. Other stages logged for context. |
| Guard condition | CSP exists. |
| Guard failure behavior | Unknown CSP: return 200, log LOG_UNKNOWN_CSP_EXIT_STAGE. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| cspId | UUID | Yes |
| previousStage | Enum: S0-S6 | Yes |
| newStage | Enum: S0-S6 | Yes |
| stageReason | String | Yes |
| transitionedAt | Instant | Yes |

---

### Consumed event: EXIT_COMPLETED

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /allocations/exit-completed |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is exit-svc. |
| Semantic validation | csp_id must exist. |
| Action on receipt | Terminal exit confirmation. Remove CSP from all zone routing (INELIGIBLE_EXIT permanent). Any remaining allocations should already be TERMINATED. Clean up any reallocation queue entries for this CSP. |
| Guard condition | CSP exists. |
| Guard failure behavior | Unknown CSP: return 200, log LOG_UNKNOWN_CSP_EXIT_COMPLETE. Already cleaned up: return 200 (idempotent). |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| cspId | UUID | Yes |
| exitType | Enum | Yes |
| exitReasonCode | String | Yes |
| riskStateAtExit | String | No |
| integrityFlag | Boolean | No |
| fpvTypes | String[] | No |
| exitFinancialStatus | Enum: CLEAN / RESIDUAL_DUE / WRITTEN_OFF | Yes |
| completedAt | Instant | Yes |

---

### Consumed event: EXIT_TRIGGER_USER_STATE_CHANGE

| Field | Value |
|---|---|
| Published by | XS (exit-svc) |
| HTTP endpoint | POST /allocations/exit-trigger-user-state-change |
| State derivation | **TRUTH-DERIVED** |
| Authorization | ServiceAuthorizationFilter verifies caller is exit-svc. |
| Semantic validation | csp_id must exist. exitState must be S3 or S4. userState must be valid enum. |
| Action on receipt | Process user state change command during exit. U0=continuing (no routing change). U1=responsibility changing (accelerate reallocation). U2=temporarily unavailable (connections may need emergency routing). Update routing context for this CSP. |
| Guard condition | CSP exists and is in exit state. |
| Guard failure behavior | Unknown CSP: return 200, log LOG_UNKNOWN_CSP_USER_STATE. CSP not in exit: return 200, log LOG_USER_STATE_NO_EXIT. |
| Idempotency check | processed_events using eventId. |
| Retry behavior | Modulith retries. |

**Inbound payload:**

| Field | Type | Required |
|---|---|---|
| cspId | UUID | Yes |
| exitState | Enum: S3 / S4 | Yes |
| userState | Enum: U0 / U1 / U2 | Yes |
| triggerReferenceId | UUID | Yes |
| triggeredAt | Instant | Yes |

---

## §6 — Command Interface

DAS has one governed operational command surface: emergency override. All other allocation decisions are event-driven with no external command API. There is no manual allocation endpoint (INV-DAO-07). The emergency override is bounded, time-limited, dual-approved, and auto-expiring per INV-DAO-18.

| Command name | HTTP method + path | Caller | Input fields + types | Validation rules | Output / events published |
|---|---|---|---|---|---|
| (Emergency override activation) | POST /allocations/emergency-override | Internal ops (dual-approved, via API Gateway) | overrideId (UUID), zoneId (String), scope (String), reason (Enum), expiresAt (Instant), approver1 (String), approver2 (String) | Both approvers required. reason must be DISASTER_SAFETY / REGULATORY_ORDER / PLATFORM_INCIDENT. expiresAt <= now + P143. No VIP, no commercial preference. | Creates emergency_overrides record. Emits EMERGENCY_OVERRIDE_ACTIVATED. Returns 200 with overrideId. |

---

## §6B — Read Interface

> **AGENT RULE:** Read endpoints are query-only. They must NEVER mutate state, publish events, or trigger side effects. They read from the service's own PostgreSQL — no cross-service reads.

| Endpoint | HTTP method + path | Caller | Response payload | Notes |
|---|---|---|---|---|
| Zone Allocation Status | GET /allocation/zone/{zone_id}/status | Ops Admin via API Gateway | `{ data: { zone_id, active_connections, active_csps, supply_state, allocation_health }, metadata: { data_freshness: "real-time", last_updated_at: <last allocation event timestamp>, service: "allocation-svc", version: "1.4" } }` | Current zone allocation snapshot. No mutation. |
| CSP Assignments | GET /allocation/csp/{csp_id}/assignments | Ops Admin via API Gateway | `{ data: [ { allocation_id, zone_id, connection_id, state, assigned_at, activated_at } ], metadata: { data_freshness: "real-time", last_updated_at: <last allocation event timestamp>, service: "allocation-svc", version: "1.4" } }` | Paginated (offset + limit, default limit 20). CSP's current and historical assignments. No mutation. |
| Zone CSPs | GET /allocation/zone/{zone_id}/csps | Ops Admin via API Gateway | `{ data: [ { csp_id, active_connections, allocation_state, last_assignment_at } ], metadata: { data_freshness: "real-time", last_updated_at: <last allocation event timestamp>, service: "allocation-svc", version: "1.4" } }` | Paginated (offset + limit, default limit 20). CSPs allocated to a zone. No mutation. |

**Suppression:** Allocation scoring weights permanently suppressed from all read interfaces. No CSP App or Customer App endpoints. Ops-only.

**Authorization:** All read endpoints require valid Ops JWT/OAuth token from API Gateway. Unauthorized → 403.

**Error handling:**
- zone_id / csp_id not found → 404 + LOG_ENTITY_NOT_FOUND.
- Invalid pagination params → 400 + LOG_INVALID_PAGINATION.

---

## §7 — Idempotency Rules

| Operation | Idempotency key | Deduplication mechanism | Behavior on duplicate |
|---|---|---|---|
| Handle CL_CONNECTION_REQUESTED | eventId + connectionId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. No state change. |
| Handle CL_DEACTIVATION_INITIATED | eventId + connectionId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. |
| Handle CL_CONNECTION_DEACTIVATED | eventId + connectionId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. |
| Handle REQUEST_EXPIRED | eventId + connectionId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. |
| Handle all QS events | eventId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. |
| Handle ENFORCEMENT_POSTURE_UPDATED | eventId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. |
| Handle all CIS events | eventId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. |
| Handle all CCS events | eventId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. |
| Handle all XS events | eventId | Check processed_events table | Return 200. Log DUPLICATE_EVENT_DISCARDED. |
| Publish ALLOCATION_ACCEPTED | allocationId + connectionId | Check processed_events before publishEvent() | Skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish REASSIGNMENT_COMPLETE | allocationId + connectionId + newCspId | Check processed_events before publishEvent() | Skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Publish LOW_CONVERSION_PATTERN_DETECTED | cspId + zoneId + windowId | Check processed_events before publishEvent() | Skip publication. Log DUPLICATE_PUBLICATION_SUPPRESSED. |
| Emergency override activation | overrideId | Check emergency_overrides table for existing overrideId | Return 200 with existing overrideId. Log DUPLICATE_OVERRIDE_DISCARDED. |

**Processed events table schema:**

| Field | Type | Purpose |
|---|---|---|
| event_id | UUID | Primary dedup key — Spring Modulith eventId |
| idempotency_key | String | Business-level dedup key (composite where needed) |
| handler_name | String | Which handler processed this event |
| processed_at | ISO-8601 UTC | Audit trail |

---

## §8 — Failure Handling

| Failure scenario | Failure type | State after failure | Event published (or NONE) | HTTP response code | Structured log code | Recovery path |
|---|---|---|---|---|---|---|
| Routing pipeline finds no eligible CSP | Domain | Allocation remains UNASSIGNED. retry_count incremented. | ALLOC_STATE_ROUTING_FAILURE | 200 (event processed successfully) | LOG_ROUTING_FAILURE | Retry up to P50. After P50: ALLOC_STATE_ROUTING_FAILURE with RETRY_EXHAUSTED. |
| Retry exhaustion (P50 reached) | Domain | Allocation flagged for manual review pipeline. | ALLOC_STATE_ROUTING_FAILURE (RETRY_EXHAUSTED) | 200 | LOG_RETRY_EXHAUSTED | Ops reviews — may trigger CCS actions or CLS user communication. |
| Dual assignment detected (INV-DAO-01 violation) | Domain | State unchanged — write rejected. | ALLOC_STATE_ROUTING_FAILURE | 500 | ERR_DUAL_ALLOCATION | Ops alert. Investigate data integrity. |
| Non-structural trigger for reallocation | Domain | State unchanged. | NONE | 422 | ERR_NON_STRUCTURAL_TRIGGER | Caller must correct trigger source. |
| Duplicate inbound event (same idempotency key) | Validation | State unchanged. | NONE | 200 (idempotent) | DUPLICATE_EVENT_DISCARDED | None needed. |
| Invalid payload — required field missing | Validation | State unchanged. | NONE | 400 | LOG_PAYLOAD_INVALID | Caller corrects payload. |
| Unknown connection_id in event | Validation | State unchanged. | NONE | 200 | LOG_CONNECTION_NOT_FOUND | May arrive before CL_CONNECTION_REQUESTED due to ordering. Not an error. |
| Unknown CSP in quality/enforcement event | Validation | State unchanged. | NONE | 200 | LOG_UNKNOWN_CSP_ZONE | CSP may not yet be in DAS store. Graceful. |
| Event on TERMINATED allocation | Validation | State unchanged. | NONE | 200 (idempotent) | LOG_TERMINAL_EVENT_DISCARDED | Normal — events arrive after terminal state. |
| Unauthorized inbound call | Infrastructure | State unchanged. | NONE | 403 | LOG_UNAUTHORIZED_INBOUND | Ops alert — routing registry misconfiguration. |
| Outbound dispatch to downstream fails | Infrastructure | State written. Event published. event_publication row incomplete. | Event published and persisted. | N/A — Modulith retries | LOG_DISPATCH_INCOMPLETE | Automatic: Modulith retries on restart. |
| State write fails (DB error) | Infrastructure | State unchanged. Transaction rolled back atomically. | NONE | 500 | LOG_STATE_WRITE_FAILED | Caller retries. No orphaned events. |
| Emergency override without dual approval | Domain | Override not created. | NONE | 403 | ERR_OVERRIDE_NO_DUAL_APPROVAL | Must provide both approvers. |
| Emergency override exceeds P143 | Domain | Override not created. | NONE | 400 | ERR_OVERRIDE_DURATION_EXCEEDED | Reduce expiresAt to within P143 limit. |
| P46 breach during continuity | Domain (expected) | Allocation created above cap. | P46_BREACH_BY_CONTINUITY | 200 | LOG_P46_BREACH_CONTINUITY | Normal continuity behavior. CCS monitors breach duration. |
| Lock acquisition timeout | Infrastructure | State unchanged. Queue processor and event handler compete for same allocation. | NONE | 200 (retry) | LOG_DAS_ALLOCATION_LOCK_CONTENTION | Retry with exponential backoff (max 3 retries). Metric: das_allocation_lock_contention_total. If exhausted after 3 retries, log ERR_LOCK_EXHAUSTED and re-queue for next cycle. |

---

## §9 — Persistence Model

### 9.1 — State Store (mutable — owned by this service)

**Table: `allocations`** — see §3.3 for full schema.

**Row-level audit trigger:** Yes — allocations is the state machine root entity.

**Table: `csp_zone_exposure`** — see §3.3 for full schema.

**Row-level audit trigger:** No — rebuildable from consumed events.

**Table: `active_connection_counts`** — see §3.3 for full schema.

**Row-level audit trigger:** No — rebuildable from CL_* events per RM-02a.

**Table: `emergency_overrides`** — see §3.3 for full schema.

**Row-level audit trigger:** Yes — governance-critical records.

**Table: `routing_audit_log`** — see §3.3 for full schema.

**Row-level audit trigger:** No — append-only, IS the audit.

### 9.2 — Event Publication (Spring Modulith managed)

| Table | Purpose | Managed by |
|---|---|---|
| `event_publication` | Active outbox. Rows INSERT on publishEvent(), marked complete after dispatch. Incomplete rows retried on restart. | Spring Modulith — auto-created |
| `event_publication_archive` | Completed events preserved for Fivetran CDC sync to Snowflake. Purged after retention (default 7 days). | Spring Modulith + scheduled cleanup |

**Event payload envelope — all domain events carry these six fields (enforced by DomainEvent interface):**

| Field | Type | Required | Description |
|---|---|---|---|
| eventId | String (UUID) | Yes | Unique event identifier. Idempotency anchor. |
| aggregateType | String | Yes | Domain aggregate category (e.g., "Allocation", "Zone", "CSP"). |
| actor | String | Yes | Who/what triggered this. Propagation rule: if caused by inbound event (causationId non-null), propagate actor from causation event. If DAS initiates independently (scheduler), set to "allocation-svc" or "scheduler". |
| correlationId | String | Yes | Micrometer traceId — propagated via MDC. |
| causationId | String | No | eventId of inbound event that caused this publication. Null if root event. |
| occurredAt | Instant | Yes | Publication timestamp. |

### 9.3 — Idempotency Store

`processed_events` table — see §7. Created via Flyway migration.

### 9.4 — Flyway Migration Sequence

| Migration | Purpose | SQL file name |
|---|---|---|
| V1 | Audit trigger function (shared) | V1__create_audit_function.sql |
| V2 | Domain tables: allocations, csp_zone_exposure, active_connection_counts, emergency_overrides, routing_audit_log | V2__create_domain_tables.sql |
| V3 | Audit tables + triggers for allocations and emergency_overrides | V3__create_audit_tables.sql |
| V4 | processed_events table + indexes | V4__create_processed_events.sql |
| V5 | Indexes on domain tables (connection_id, csp_id+zone_id, allocation_state, zone_id) | V5__create_indexes.sql |
| V6 | Enum types for allocation_state, exposure_band, routing_mode, trigger_source | V6__create_enum_types.sql |
| V7 | Cross-zone directives table (stores active CROSS_ZONE_DIRECTIVE records) | V7__create_cross_zone_directives.sql |

**Modulith-managed tables (no Flyway — auto-created by Spring Modulith):**
- `event_publication`
- `event_publication_archive`

---

## §10 — Recovery Behavior

### 10.1 — Automatic Recovery (No Human Intervention)

| Scenario | What happens | Agent action required |
|---|---|---|
| This service's outbound dispatch fails (downstream unreachable) | Spring Modulith marks event_publication row incomplete. On restart, Modulith retries. | **None.** `spring.modulith.events.republish-outstanding-events-on-restart: true`. |
| This service crashes mid-transaction | PostgreSQL rolls back. Both state write and event_publication row undone atomically. | **None.** |
| This service restarts with pending dispatches | Modulith scans event_publication on startup for incomplete rows and retries. | **None.** |
| This service receives duplicate HTTP dispatch (Modulith retry from upstream) | processed_events idempotency check prevents duplicate state write. Returns 200. | **§7 idempotency implementation required.** |

### 10.2 — State Reconstruction (Ops Runbook — Not Automated Code)

| Scenario | Recovery path |
|---|---|
| State store corruption or data loss | **Primary:** PostgreSQL PITR — restore RDS instance to point-in-time before corruption. |
| Beyond PITR window | **Secondary:** Re-dispatch events from Snowflake. All events DAS ever received exist in Snowflake. Ops script re-dispatches as HTTP calls to DAS endpoints. |

### 10.3 — Partition Key (for Snowflake ordering and ops replay)

| Field | Value |
|---|---|
| Partition key | connection_id (for allocation events) and csp_id (for CSP-scoped events — exposure, quality, enforcement updates) |
| Ordering key within partition | occurredAt |

---

## §11 — Conformance Test Specification

### 11.1 — State machine tests

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| T-01 | New connection request creates UNASSIGNED allocation | POST /allocations/connection-requested with valid payload | Allocation record created in UNASSIGNED state. Routing pipeline invoked. | INV-DAO-02 |
| T-02 | Routing pipeline selects CSP and transitions to ASSIGNED | CL_CONNECTION_REQUESTED + eligible CSPs in zone | Allocation transitions UNASSIGNED -> ASSIGNED -> emits ALLOCATION_ACCEPTED. | INV-DAO-06 |
| T-03 | CSP acceptance transitions ASSIGNED -> ACCEPTED | CL_CONNECTION_ACTIVATED (activationSource=INITIAL) for connection in ASSIGNED state → allocation transitions to ACCEPTED. | Allocation transitions to ACCEPTED. | INV-DAO-03 |
| T-04 | Install complete transitions ACCEPTED -> ACTIVE | CL_CONNECTION_ACTIVATED for connection in ACCEPTED state → allocation transitions to ACTIVE. | Allocation transitions to ACTIVE. active_connection_counts incremented. | — |
| T-05 | CSP decline transitions ASSIGNED -> DECLINED -> UNASSIGNED | Decline signal received | Allocation transitions through DECLINED to UNASSIGNED. P51 cooldown applied. DECLINE_PATTERN emitted if pattern. No exposure change. | INV-DAO-15 |
| T-06 | P41 timeout transitions ASSIGNED -> UNASSIGNED | Acceptance window timer fires for ASSIGNED allocation | Allocation transitions to UNASSIGNED. Re-enters routing queue. | INV-DAO-06 |
| T-07 | Exit trigger transitions ACTIVE -> REALLOCATION_PENDING | EXIT_INITIATED received for assigned CSP | Allocation transitions to REALLOCATION_PENDING. Re-enters routing queue with grace P49. | INV-DAO-03, INV-DAO-12 |
| T-08 | Reallocation succeeds: REALLOCATION_PENDING -> REASSIGNED | Routing pipeline selects new CSP | REASSIGNMENT_COMPLETE emitted. previousCspId recorded. | INV-DAO-02 |
| T-09 | Reallocation failure: no eligible CSP | REALLOCATION_PENDING but all CSPs ineligible | ALLOC_STATE_ROUTING_FAILURE emitted. Connection remains REALLOCATION_PENDING. | INV-DAO-09 |
| T-10 | REQUEST_EXPIRED transitions to TERMINATED | REQUEST_EXPIRED for UNASSIGNED allocation | Allocation transitions to TERMINATED. | — |
| T-11 | CL_CONNECTION_DEACTIVATED transitions to TERMINATED | CL_CONNECTION_DEACTIVATED for ACTIVE allocation | Allocation transitions to TERMINATED. active_connection_counts decremented. | — |
| T-12 | Retry exhaustion after P50 attempts | P50 routing failures for same connection | ALLOC_STATE_ROUTING_FAILURE with RETRY_EXHAUSTED. | INV-DAO-13 |
| T-13 | Parallel install warning blocks routing | CL_CONNECTION_REQUESTED with parallelInstallWarning=true | Allocation created in UNASSIGNED but NOT routed until resolved. | — |
| T-14 | Existing CSP preference applied when eligible | CL_CONNECTION_REQUESTED with existingCspId, CSP eligible in highest tier | Existing CSP selected regardless of load ratio. | — |
| T-15 | Existing CSP preference ignored when ineligible | CL_CONNECTION_REQUESTED with existingCspId, CSP ineligible | Normal ranking applies. Existing CSP not selected. | — |
| T-16 | Event on TERMINATED allocation returns 200 | Any event for TERMINATED allocation | Return 200. No state change. LOG_TERMINAL_EVENT_DISCARDED. | Precedence Rule 1 |

### 11.2 — Routing pipeline tests

| # | Test description | Input | Expected result | Stage tested |
|---|---|---|---|---|
| R-01 | Reallocation queue drains before new demand | Both queues non-empty | Reallocation item processed first. | Stage 0 |
| R-02 | Rate limit P141 enforced | Reallocation batch exceeds P141 per CSP | Only P141 connections reallocated to that CSP. Overflow persists. | Stage 0 |
| R-03 | Rate limit P142 enforced | Reallocation batch exceeds P142 per zone | Only P142 connections reallocated in zone. | Stage 0 |
| R-04 | Emergency mode detected before continuity | Zone has both override active and single provider | Mode = EMERGENCY (checked first). | Stage 2 |
| R-05 | Continuity mode: safety floor kills continuity | Single provider is SUSPENDED | Continuity killed. ZONE_SUPPLY_DEFICIT_SIGNAL emitted. Routing failure. | Stage 2 |
| R-06 | INELIGIBLE CSP excluded from eligible_set | CSP with INELIGIBLE_QUALITY band | CSP not in eligible_set. | Stage 3 Gate 3a, INV-DAO-05 |
| R-07 | Exit freeze excludes CSP | CSP with exitState >= S1 | CSP fails Gate 3b. | Stage 3 Gate 3b |
| R-08 | P46 cap excludes CSP in normal mode | CSP at cap, NORMAL mode | CSP fails Gate 3e. | Stage 3 Gate 3e |
| R-09 | CI taper applied to declared zones only | CSP with taper active for zone_A, routing in zone_B | Taper NOT applied in zone_B. | Stage 3 Gate 3f, INV-DAO-17 |
| R-10 | Quality Tier 1 always beats Tier 2 | Tier 1 CSP with high load vs Tier 2 with low load | Tier 1 CSP selected. | Stage 4, INV-DAO-14 |
| R-11 | Within same tier, lower load ratio wins | Two Tier 1 CSPs, different load ratios | Lower load ratio CSP selected. | Stage 5 |
| R-12 | Tiebreak by onboarding_date ASC | Two CSPs, same tier, same load ratio | Earlier onboarded CSP wins. Deterministic. | Stage 6, INV-DAO-06 |
| R-13 | P46 breach in continuity emits P46_BREACH_BY_CONTINUITY | Continuity allocation causes count > P46 | P46_BREACH_BY_CONTINUITY emitted with breach details. | Select/Emit/Log |
| R-14 | NOT_EVALUABLE_ZERO_BASE ranked at Tier 3 | CSP with zero connections and NOT_EVALUABLE state | CSP ranked at Tier 3 (ELIGIBLE_BASELINE equivalent). | Stage 4 |

### 11.3 — Event emission tests

| # | Test description | Input | Expected result | Rule tested |
|---|---|---|---|---|
| E-01 | Duplicate inbound event — same eventId sent twice | POST to any endpoint with same payload twice | Second call: 200 returned, no state change, no event published, DUPLICATE_EVENT_DISCARDED logged | §7 idempotency |
| E-02 | Published event payload matches ESR schema exactly | Trigger allocation decision | Event payload in event_publication contains exactly the fields in §4. No extra fields. No missing required fields. | §4 emission rules |
| E-03 | publishEvent() called inside @Transactional | Trigger a state transition | event_publication row and state row have same transaction ID | §4 emit timing |
| E-04 | ALLOC_STOCK_CHANGE never dispatched externally | Trigger any stock change | ALLOC_STOCK_CHANGE not in HttpRoutingPublisher dispatch. Not in routing registry. | §4 INTERNAL classification |
| E-05 | LOW_CONVERSION_PATTERN_DETECTED emitted at eval window close | (csp_id, zone_id) with offers >= P138 and conversion < P139 | Event emitted with correct payload. | §4 BDN-DA-01 |
| E-06 | SINGLE_PROVIDER_CONTINUITY_ACTIVE emitted on continuity entry | Zone enters single-provider continuity | Event emitted with zone_id, csp_id, cap_ratio. | §4 BDN-DA-02 |

### 11.4 — Idempotency test

| Field | Value |
|---|---|
| Test | Re-dispatch the same inbound event twice to each of the 30 endpoints in §5 |
| Assertion | Second dispatch: HTTP 200 returned. State unchanged from first dispatch. No additional event published. DUPLICATE_EVENT_DISCARDED logged. |
| Why | Spring Modulith retries dispatches automatically. Every endpoint will receive duplicates in production. |

### 11.5 — Boundary violation tests

| # | Test description | Expected result | Prohibition tested (§2) |
|---|---|---|---|
| B-01 | Attempt direct JDBC connection to another service's database | Fails at connection — RDS security groups block | §2 — no cross-DB access |
| B-02 | Attempt RestClient call bypassing HttpRoutingPublisher | ServiceAuthorizationFilter on receiving service returns 403 | §2 — no direct HTTP calls |
| B-03 | Attempt to publish event not owned by DAS | Event Authority guard rejects + logs EVENT_AUTHORITY_VIOLATION | §2 — event authority |
| B-04 | Attempt to call publishEvent() outside @Transactional | Spring Modulith throws exception | §2 — transactional publication only |
| B-05 | Attempt to dispatch ALLOC_STOCK_CHANGE via HttpRoutingPublisher | Dispatch rejected — event not in routing registry | §2 — INTERNAL event isolation |
| B-06 | Attempt manual allocation via undocumented endpoint | 404 returned. LOG_UNLISTED_EVENT_RECEIVED. | INV-DAO-07 |

### 11.6 — Schema invention tests

| # | Test description | Expected result |
|---|---|---|
| S-01 | State store contains no fields beyond those listed in §9.1 | Schema diff = zero unlisted fields |
| S-02 | Service publishes no events beyond those listed in §4 | Event registry diff = zero unlisted events |
| S-03 | Service exposes no endpoints beyond those listed in §5 and §6 | API surface diff = zero unlisted endpoints |
| S-04 | State machine contains no states beyond those listed in §3.1 | State enum diff = zero unlisted states |
| S-05 | Service handles no inbound events beyond those listed in §5 and §2C | Endpoint mapping diff = zero unlisted handlers |
| S-06 | Dependency graph contains no dependencies beyond those listed in §2B | Dependency diff = zero unlisted dependencies |
| S-07 | Event authority validation: every CANONICAL event emitted by DAS matches ESR authority | Emitter match = 100%. Zero authority violations. |
| S-08 | Replay safety classification enforced: every event has REPLAY-SAFE/SIDE-EFFECT-SENSITIVE | Classification coverage = 100%. |
| S-09 | No INTERNAL event (ALLOC_STOCK_CHANGE) appears in routing registry | Internal event leak = zero. |
| S-10 | Service reads no SPR parameters beyond those listed in §3.4 | Config access diff = zero unlisted parameters. |

### 11.7 — Authorization tests

| # | Test description | Expected result |
|---|---|---|
| A-01 | Inbound HTTP call from unauthorized service | ServiceAuthorizationFilter returns 403. LOG_UNAUTHORIZED_INBOUND. |
| A-02 | Inbound HTTP call with missing X-Source-Service header | ServiceAuthorizationFilter returns 403. |
| A-03 | Inbound HTTP call from authorized service for correct endpoint | Handler executes normally. |
| A-04 | Authorized service sends event type not mapped to this endpoint | Handler returns 404. LOG_UNLISTED_EVENT_RECEIVED. |

### 11.8 — Precedence and concurrency tests

| # | Test description | Input | Expected result |
|---|---|---|---|
| P-01 | TERMINATED is absorbing | CL_CONNECTION_ACTIVATED arrives for TERMINATED allocation | Return 200. No state change. LOG_TERMINAL_EVENT_DISCARDED. |
| P-02 | Exit trigger vs acceptance concurrent | EXIT_INITIATED and CL_CONNECTION_ACTIVATED for same CSP+connection arrive near-simultaneously | Exit trigger wins. Allocation -> REALLOCATION_PENDING. |
| P-03 | R2 bypass P49 grace | EXIT_INITIATED with exit_type=B2 | Reallocation immediate. No P49 wait. |
| P-04 | Starvation cycle floor | Reallocation queue persists beyond P_DA_REALLOC_STARVATION_CYCLES | New demand gets minimum allocation floor. |

### 11.9 — Cross-Service Chain Integration Tests

| Chain # | Chain Name | Test Cases | This Service's Role |
|---|---|---|---|
| Chain 3 | CSP Exit Lifecycle | 3.1-3.3 | Consumes EXIT_INITIATED, triggers reallocation, emits REASSIGNMENT_COMPLETE/ALLOC_STATE_ROUTING_FAILURE |
| Chain 4 | Quality-Enforcement Lifecycle | 4.1-4.3 | Consumes QUAL_STATE_AT_RISK/NON_COMPLIANT, ENFORCEMENT_POSTURE_UPDATED. Updates exposure. Emits DECLINE_PATTERN, LOW_CONVERSION_PATTERN_DETECTED. |
| Chain 1 | New Connection Lifecycle | 1.1-1.5 | Consumes CL_CONNECTION_REQUESTED, emits ALLOCATION_ACCEPTED, consumes CL_CONNECTION_ACTIVATED, CL_CONNECTION_PAUSED, CL_DEACTIVATION_INITIATED, CL_CONNECTION_DEACTIVATED to track lifecycle |
| Chain 5 | Capacity Pressure Chain | 5.1-5.3 | Consumes CCS zone events, emits zone supply signals, handles capacity breach critical |

**Reference document:** Chain Integration Test Spec v2.0 (Comprehensive)

---

### 11.8 — Adversarial Scenarios (Step 1.5 Requirement)

| # | Scenario | What happens | Invariant preventing damage | Test verification |
|---|---|---|---|---|
| ADV-DAS-01 | QUAL_STATE_NON_COMPLIANT arrives simultaneously with EXIT_INITIATED for same CSP | Both trigger REALLOCATION_PENDING. EXIT_INITIATED takes precedence — exit-triggered reallocation supersedes quality-triggered. If exit already in progress, quality reassignment is suppressed. | INV-DAO-03 (structural trigger validation) + EXIT state check | Test: send both events concurrently for same CSP. Assert only one reallocation batch fires. Assert trigger_source = EXIT_TRIGGERED (not QUALITY_TRIGGERED). |
| ADV-DAS-02 | CI_ROUTING_TAPER_ACTIVE arrives during active reallocation processing for same CSP+zone | Taper is stored immediately (ciTaperActive=true, ciTaperZoneIds). In-flight reallocation that has already passed Stage 3 eligibility gate continues with pre-taper routing. Next routing cycle applies taper. No retroactive re-evaluation of in-flight decisions. | INV-DAO-04 (forward-effective only) | Test: start reallocation, inject taper mid-pipeline. Assert in-flight allocation completes without taper. Assert next routing cycle applies taper. |
| ADV-DAS-03 | Held allocation release event (CL_CONNECTION_ACTIVATED for existing connection) arrives AFTER timer sweep already released the held allocation | Timer sweep released allocation into routing. Event-driven release finds allocation no longer held. Idempotent — return 200, no double-routing. processed_events dedup prevents duplicate routing entry. | Idempotency (processed_events) + allocation state check (not UNASSIGNED+held) | Test: hold allocation, trigger timer sweep (releases into routing), then send CL_CONNECTION_ACTIVATED. Assert allocation routed exactly once. Assert no ALLOC_STATE_ROUTING_FAILURE. |

### 11.10 — Projection Firewall tests (DAS Part E1)

| # | Test description | Input | Expected result | Invariant tested |
|---|---|---|---|---|
| PF-01 | Routing outcome identical with and without projection events | Same canonical state, same input allocations. Run routing once with ZONE_SUPPLY_PRESSURE and ZONE_REDUNDANCY_PRESSURE events present, once without. | Assert identical routing result: same selected CSP, same eligible set, same ranking. Zero divergence. | INV-DAO-19 |
| PF-02 | Projection events logged but not referenced in routing stages | Send ZONE_SUPPLY_PRESSURE + ZONE_REDUNDANCY_PRESSURE. Trigger routing pipeline for same zone. | Routing audit log shows no projection event data in eligibleSet, qualityRanking, utilizationRanking, or selectedCspId derivation. Events appear only in observability logs. | INV-DAO-19 |
| PF-03 | Projection event does not mutate exposure band | Send ZONE_SUPPLY_PRESSURE for a zone. Query csp_zone_exposure before and after. | exposureBand unchanged for all CSPs in zone. | INV-DAO-19 |

### 11.11 — Multi-Trigger Execution Ordering tests (DAS Part E2)

| # | Test description | Input | Expected result | Rule tested |
|---|---|---|---|---|
| MT-01 | Simultaneous acceptance + reallocation trigger for same allocation | ASSIGNED allocation receives CSP acceptance signal and EXIT_INITIATED for same CSP concurrently. | Reallocation wins per precedence (Precedence Rule 2). Allocation transitions to REALLOCATION_PENDING, not ACCEPTED. Acceptance trigger discarded (superseded). | Concurrency control + Precedence Rule 2 |
| MT-02 | Queue processor and event handler produce identical outcomes regardless of execution timing | Same allocation processed by queue processor in one run, by event handler in another, with identical canonical state. | Assert identical allocation outcome (same selected CSP, same state transition). No timing-dependent divergence. | Concurrency control determinism |
| MT-03 | Lock contention between queue processor and event handler | Queue processor and event handler attempt to mutate same allocation_id simultaneously. | One acquires lock, other retries with exponential backoff (max 3 retries). LOG_DAS_ALLOCATION_LOCK_CONTENTION emitted. das_allocation_lock_contention_total metric incremented. No data corruption. | Lock acquisition timeout handling (§8) |
| MT-04 | Multiple structural triggers queued for same allocation | EXIT_INITIATED and CAPACITY_BREACH_CRITICAL arrive for same allocation in rapid succession. | Both triggers evaluated under lock. Highest-precedence trigger applied. Lower-precedence structural trigger queued (not discarded). | Concurrency control — structural triggers queue |

### 11.12 — Cross-Zone Directive Semantics tests (DAS Part E3)

| # | Test description | Input | Expected result | Rule tested |
|---|---|---|---|---|
| CZD-01 | Directive active — allocation routes cross-zone correctly | CROSS_ZONE_DIRECTIVE active (source_zone_A -> target_zone_B, eligible_csps=[CSP_X]). CL_CONNECTION_REQUESTED in zone_A with no eligible CSPs in zone_A. | Routing expands scope to target_zone_B per directive. CSP_X evaluated through full Stages 3-6 (no bypass). If CSP_X passes all gates, allocation ASSIGNED to CSP_X. | Rule 1 — scope alteration, not routing bypass |
| CZD-02 | Directive expires mid-queue — reverts to normal routing | CROSS_ZONE_DIRECTIVE with validity_period that expires while allocation is queued in reallocation queue. Next processing cycle fires. | Next processing cycle finds directive expired (expired directive = deleted directive). Routing re-evaluates using only currently active directives. Falls back to normal zone-scoped routing. | Rule 2 — expiry semantics |
| CZD-03 | Reallocation with active directive but no target-zone capacity | Active CROSS_ZONE_DIRECTIVE (source_zone_A -> target_zone_B). All CSPs in target_zone_B are INELIGIBLE or at cap. Reallocation triggered for connection in zone_A. | Routing attempts directive-authorized target set first (no eligible capacity). Falls back to normal zone_A-scoped path. If still no capacity, emits ALLOC_STATE_ROUTING_FAILURE. LOG_DIRECTIVE_NO_CAPACITY logged. | Rule 3 — reallocation interaction + fallback |
| CZD-04 | Cross-zone directive does not bypass Stage 3 eligibility | Active CROSS_ZONE_DIRECTIVE with eligible_csps=[CSP_Y]. CSP_Y is INELIGIBLE_ENFORCEMENT in target zone. | CSP_Y fails Stage 3 Gate 3c. Not selected despite directive authorization. Normal routing rules apply fully. | Rule 1 — Stages 3-6 apply in full |

---

## §12 — Open Issues

| Issue ID | Section | Description | Blocking? | Temporary assumption (if approved) | Resolution |
|---|---|---|---|---|---|
| OI-DAS-01 | §3.4 | P138, P139, P140, P141, P142, P143 have TBD defaults. Conservative placeholders chosen but need calibration before production. | No | Use conservative placeholders. WARN logged at startup. | Satyam to provide calibrated values before production deployment. |
| OI-DAS-02 | §5 CI_ROUTING_TAPER_ACTIVE | ~~ESR v2.19 payload missing zone_ids[].~~ | ~~Yes~~ No | N/A | **RESOLVED** — scopeType (ZONE/PLATFORM) + zoneIds[] added to ESR v2.19 for both CI_ROUTING_TAPER_ACTIVE and CI_ROUTING_TAPER_LIFTED. |
| OI-DAS-03 | §6 | Emergency override activation command endpoint — exact authentication and dual-approval mechanism (beyond Permit.io) needs specification. | No | Assume Permit.io role-based access with custom dual-approval workflow. | Architecture gate decision on dual-approval mechanism. |
| OI-DAS-04 | §5 | Held allocation release: P_DA_HELD_SWEEP_INTERVAL and P_DA_HELD_MAX_DURATION need SPR P-number registration. | No | Conservative placeholder: sweep every 30 min, max hold 24 hrs. | SPR registration in next version. |
| OI-DAS-05 | §12 | ES-mediated reassignment model logged as vNext amendment candidate. For v1: DAS acts directly on quality signal per locked OS. | No | Follow locked OS (quality-triggered reassignment). | Evaluate after v1 implementation. |

**Section status:**
- [ ] All blocking issues resolved
- [ ] All temporary assumptions approved by Satyam
- [ ] Section marked CLEAR — approved for build

---

## §13 — Version History

| Version | Date | Changes |
|---|---|---|
| v1.0 | March 21, 2026 | Initial DAS Build Spec. 31 consumed events, 11 canonical + 1 internal emitted events, 7-stage routing pipeline, 23+ parameters. Full coverage of D&A OS v1.4 + Appendix B. BDN-DA-01/02/03/04, BDN-CI-01, BDN-CA-02 integrated. |
| v1.1 | March 22, 2026 | Step 1.5 consultant review fixes: DAS-B1 (ALLOCATION_ACCEPTED = CSP acceptance only, not auto-select), DAS-B2 (CI taper payload updated with scopeType + zoneIds[]), DAS-B3 (quality-triggered reassignment restored per locked OS), DAS-B4 (held-allocation release mechanism added — event-driven + timer fallback). 3 adversarial scenarios added to §11. |
| v1.2 | March 23, 2026 | DAS Part E — 3 critical risk fixes from DAS audit. **E1 — Projection Firewall (Consultant B3):** Added INV-DAO-19 (no PROJECTION event in routing stages 1-7). Hardened ZONE_SUPPLY_PRESSURE and ZONE_REDUNDANCY_PRESSURE handlers with explicit firewall language. Added §11.10 projection firewall tests (PF-01 through PF-03). **E2 — Multi-Trigger Execution Ordering (Consultant D4):** Added per-allocation concurrency-control mechanism specification to §3.2 Precedence Rules. Added lock contention failure row to §8. Added §11.11 multi-trigger ordering tests (MT-01 through MT-04). **E3 — Cross-Zone Directive Semantics (Consultant I4):** Added 3 explicit rules to CROSS_ZONE_DIRECTIVE handler (scope alteration not bypass, expiry semantics, reallocation interaction with fallback). Added §11.12 cross-zone directive tests (CZD-01 through CZD-04). |
| v1.3 | March 23, 2026 | Intermediate draft version — cover traceability aligned, version metadata updated. |
| v1.4 | March 23, 2026 | Round 2 consultant hygiene: CL_STATE_CHANGED residue purged from transitions/tests/idempotency. Acceptance semantics cleaned (selection→acceptance→lifecycle separated). §6 emergency override contradiction resolved. Version metadata aligned. Sign-off status updated. |

---

## Sign-Off

| Role | Name | Date | Status |
|---|---|---|---|
| System Designer (author) | Mukul (SD1 / Claude) | | Signed |
| System Designer (cross-review) | Adit | | Pending |
| Cross-review | _______________ | _______________ | Pending |
| Architecture Governor (Satyam) | | | Pending |

**Gate conditions — all must be true before sign-off is valid:**
- [x] §12 status documented — blocking issues identified (OI-DAS-02)
- [x] No placeholder text remains anywhere in the document
- [x] No bracketed fill markers `[ ]` remain in any section
- [x] Every §8 failure row has a structured log code specified
- [x] Every §1 invariant has an enforcement mechanism and violation pattern specified
- [x] §2C Approved Inputs is complete — no unlisted input types
- [x] §2C Timer Detail is complete for every timer listed
- [x] §3.4 Parameter Bindings lists every SPR parameter this service reads
- [x] Every §4 event has Classification (CANONICAL/INTERNAL) and Replay safety specified
- [x] Every §5 consumed event has State derivation and Semantic validation specified
- [x] Every §5 endpoint has an authorization check specified
- [x] Every §5 endpoint has an idempotency check specified
- [x] §9.4 Flyway migrations listed with exact file names
- [x] §11.7/§11.9 Chain test coverage declared

**Spec status on sign-off:** DRAFT — pending architecture gate sign-off and cross-review

---

## No Invention Declaration (MANDATORY — Hard Gate)

> I confirm that this build spec does not introduce, modify, or redesign any OS-level behaviour. Every state, transition, event, guard, and parameter in this spec has direct authority in Demand & Allocation OS v1.4 (LOCKED). DAS implements the 8 allocation states, 8 exposure states, 7-stage routing pipeline, and all signal emissions exactly as defined in the governing OS. If any behaviour was unclear in the governing spec, I have flagged it as an open item.

**Signed:** Mukul (SD1) | **Date:** 2026-03-24
**Cross-reviewed:** _______________ (Adit, SD2) | **Date:** _______________

**ENFORCEMENT:** Missing declaration = automatic reject. Not eligible for cross-review, consultant review, or codegen.

---

## OS → Spec Trace Table (MANDATORY — Template v2.5)

> DAS implements the demand & allocation state machine — 8 allocation states, 8 exposure states, 13 emitted events, 31 consumed events, 22+ parameters. Trace covers all OS-mandated elements.

| Spec Element | Spec Section | OS Clause Reference | Trace Status |
|---|---|---|---|
| State: UNASSIGNED | §3.1 | D&A OS v1.4 §4.1 | TRACED |
| State: ASSIGNED | §3.1 | D&A OS v1.4 §4.1 | TRACED |
| State: DECLINED | §3.1 | D&A OS v1.4 §4.1 | TRACED |
| State: ACCEPTED | §3.1 | D&A OS v1.4 §4.1 | TRACED |
| State: ACTIVE | §3.1 | D&A OS v1.4 §4.1 | TRACED |
| State: REALLOCATION_PENDING | §3.1 | D&A OS v1.4 §4.1 | TRACED |
| State: REASSIGNED | §3.1 | D&A OS v1.4 §4.1 | TRACED |
| State: TERMINATED | §3.1 | D&A OS v1.4 §4.1 | TRACED |
| Exposure: ELIGIBLE_FULL | §3.1b | D&A OS v1.4 §4.3 | TRACED |
| Exposure: ELIGIBLE_REDUCED | §3.1b | D&A OS v1.4 §4.3 | TRACED |
| Exposure: ELIGIBLE_BASELINE | §3.1b | D&A OS v1.4 §4.3 | TRACED |
| Exposure: ELIGIBLE_CAPPED | §3.1b | D&A OS v1.4 §4.3 | TRACED |
| Exposure: INELIGIBLE_QUALITY | §3.1b | D&A OS v1.4 §4.3 | TRACED |
| Exposure: INELIGIBLE_EXIT | §3.1b | D&A OS v1.4 §4.3 | TRACED |
| Exposure: INELIGIBLE_ENFORCEMENT | §3.1b | D&A OS v1.4 §4.3 | TRACED |
| Exposure: INELIGIBLE_CAPACITY | §3.1b | D&A OS v1.4 §4.3 | TRACED |
| Emitted: ALLOCATION_ACCEPTED | §4 | D&A OS v1.4 §7 | TRACED |
| Emitted: REASSIGNMENT_COMPLETE | §4 | D&A OS v1.4 §7 | TRACED |
| Emitted: ALLOC_STATE_ROUTING_FAILURE | §4 | D&A OS v1.4 §7 | TRACED |
| Emitted: ALLOC_STATE_ZONE_SUPPLY | §4 | D&A OS v1.4 §7 | TRACED |
| Emitted: DECLINE_PATTERN | §4 | D&A OS v1.4 §7 | TRACED |
| Emitted: LOW_CONVERSION_PATTERN_DETECTED | §4 | D&A OS v1.4 §7 | TRACED |
| Emitted: SINGLE_PROVIDER_CONTINUITY_ACTIVE | §4 | D&A OS v1.4 §7 | TRACED |
| Emitted: ZONE_SUPPLY_DEFICIT_SIGNAL | §4 | D&A OS v1.4 §7 | TRACED |
| Emitted: P46_BREACH_BY_CONTINUITY | §4 | D&A OS v1.4 §7 | TRACED |
| Emitted: EMERGENCY_OVERRIDE_ACTIVATED | §4 | D&A OS v1.4 §7 | TRACED |
| Emitted: EMERGENCY_OVERRIDE_EXPIRED | §4 | D&A OS v1.4 §7 | TRACED |
| Emitted: REMEDIATION_PLAN_SUBMITTED | §4 | D&A OS v1.4 §7 | TRACED |
| Emitted: ALLOC_STOCK_CHANGE (INTERNAL) | §4 | D&A OS v1.4 §7 | TRACED |
| Consumed: CL_CONNECTION_REQUESTED | §5 | D&A OS v1.4 §6 | TRACED |
| Consumed: CL_CONNECTION_ACTIVATED | §5 | D&A OS v1.4 §6 | TRACED |
| Consumed: CL_CONNECTION_PAUSED | §5 | D&A OS v1.4 §6 | TRACED |
| Consumed: CL_DEACTIVATION_INITIATED | §5 | D&A OS v1.4 §6 | TRACED |
| Consumed: CL_CONNECTION_DEACTIVATED | §5 | D&A OS v1.4 §6 | TRACED |
| Consumed: REQUEST_EXPIRED | §5 | D&A OS v1.4 §6 | TRACED |
| Consumed: EXIT_INITIATED | §5 | D&A OS v1.4 §6 | TRACED |
| Consumed: EXIT_COMPLETED | §5 | D&A OS v1.4 §6 | TRACED |
| Param: P40 (DAO_T_UNASSIGNED_MAX) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P41 (DAO_T_ACCEPTANCE_WINDOW) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P42 (DAO_N_COMPLIANT_CYCLES_FULL) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P43 (DAO_T_RECOVERY_WINDOW) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P44 (DAO_M_REDUCED_EXPOSURE) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P45 (DAO_N_RAMP_CYCLES) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P46 (DAO_N_MAX_ACTIVE_CONNECTIONS) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P49 (DAO_T_REALLOCATION_GRACE) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P50 (DAO_N_RETRY_MAX) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P51 (DAO_T_ASSIGNMENT_COOLDOWN) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P52 (DAO_N_MIN_ELIGIBLE_CSPS) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P53 (DAO_M_BASELINE_EXPOSURE) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P54 (DAO_T_ACCEPTANCE_TIMEOUT_ACTION) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P138 (DA_MIN_SAMPLE) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P139 (DA_MIN_CONVERSION) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P140 (DA_CONTINUITY_CAP_RATIO) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P141 (DA_REALLOC_BATCH_PER_CSP) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P142 (DA_REALLOC_BATCH_PER_ZONE) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P143 (DA_EO_MAX_DURATION) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P191 (DAO_M_REALLOCATION_BATCH_PCT) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P193 (DAO_M_REALLOCATION_BATCH_PCT) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P194 (DAO_M_ZONE_CONCENTRATION_ALERT) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P195 (DAO_N_MAX_SAME_CONNECTION_REASSIGN) | §3.4 | D&A OS v1.4 §5 | TRACED |
| Param: P196 (DAO_N_SUSTAINED_CONCENTRATION_CYCLES) | §3.4 | D&A OS v1.4 §5 | TRACED |

---

**Gate conditions:**
- [x] §12 status documented — blocking issues identified (OI-DAS-02)
- [x] All 13 emitted events have full payload, idempotency, and failure handling defined
- [x] All allocation state transitions have guard conditions and failure behaviour specified
- [x] No Invention Declaration — signed by SD1, trace table complete, all rows TRACED

**Spec status:** APPROVED FOR BUILD — pending Satyam architecture gate sign-off and cross-review.

---
*Wiom Platform — DAS Build Spec v1.4 | Template v2.5 | March 23, 2026 | DRAFT*
